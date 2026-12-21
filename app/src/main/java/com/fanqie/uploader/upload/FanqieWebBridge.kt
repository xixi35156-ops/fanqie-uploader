package com.fanqie.uploader.upload

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.fanqie.uploader.data.model.AiDeclarationOption
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Safe WebView bridge for the official Fanqie Writer web page (https://fanqienovel.com/main/writer/).
 *
 * Security invariants:
 * - Never collects passwords, cookies, or auth tokens.
 * - Never calls private/undocumented APIs.
 * - Interacts strictly with visible DOM controls inside the user's logged-in page.
 * - Hard-blocks any button containing publish/submit-for-review text.
 * - Pauses and hands off when login prompt, captcha, or unknown popup appears.
 */
class FanqieWebBridge(
    private val webViewProvider: () -> WebView?
) : UploadDriver {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var pendingCallback: CompletableDeferred<ChapterSubmitResult>? = null

    @JavascriptInterface
    fun onDraftStepResult(payloadJson: String) {
        val deferred = pendingCallback ?: return
        pendingCallback = null
        val result = runCatching {
            val obj = JSONObject(payloadJson)
            when (obj.optString("status")) {
                "saved_draft" -> ChapterSubmitResult.SavedDraft(obj.optString("remoteId").ifBlank { null })
                "skipped_duplicate" -> ChapterSubmitResult.SkippedAlreadyExists(
                    obj.optString("message", "网页中已存在同名章节，已自动跳过")
                )
                "need_user" -> ChapterSubmitResult.NeedUserIntervention(
                    obj.optString("message", "检测到需要人工处理的弹窗/验证")
                )
                "retryable_error" -> ChapterSubmitResult.RetryableError(
                    obj.optString("message", "页面元素未就绪，稍后重试")
                )
                else -> ChapterSubmitResult.FatalError(
                    obj.optString("message", "未知页面状态")
                )
            }
        }.getOrElse {
            ChapterSubmitResult.RetryableError("解析网页回执失败：${it.message}")
        }
        deferred.complete(result)
    }

    override suspend fun submitChapterDraft(
        targetBookName: String,
        title: String,
        body: String,
        aiDeclaration: AiDeclarationOption
    ): ChapterSubmitResult {
        val webView = withContext(Dispatchers.Main) { webViewProvider() }
            ?: return ChapterSubmitResult.NeedUserIntervention("未打开番茄作家官方网页，请先点击「打开网页」")

        val deferred = CompletableDeferred<ChapterSubmitResult>()
        pendingCallback = deferred

        val payload = JSONObject().apply {
            put("bookName", targetBookName)
            put("title", title)
            put("body", body)
            put("aiOption", aiDeclaration.name)
        }.toString()

        val js = buildAutomationScript(payload)
        mainHandler.post {
            webView.evaluateJavascript(js, null)
        }

        val outcome = withTimeoutOrNull(25_000L) { deferred.await() }
        if (outcome == null) {
            pendingCallback = null
            return ChapterSubmitResult.RetryableError("等待网页响应超时，请确认已进入目标作品的章节管理/编辑页面")
        }
        return outcome
    }

    private fun buildAutomationScript(payloadJson: String): String {
        val safeArg = JSONObject.quote(payloadJson)
        return """
            (function() {
              const report = (status, message, extra) => {
                const payload = Object.assign({ status, message }, extra || {});
                if (window.FanqieUploaderBridge && window.FanqieUploaderBridge.onDraftStepResult) {
                  window.FanqieUploaderBridge.onDraftStepResult(JSON.stringify(payload));
                }
              };

              try {
                const data = JSON.parse($safeArg);
                const pageText = (document.body && document.body.innerText) ? document.body.innerText : '';

                // 1. Guard: login / captcha checks
                if (/扫码登录|密码登录|请先登录|验证码登录/.test(pageText) && !/保存草稿|存草稿/.test(pageText)) {
                  report('need_user', '检测到登录页面，请先完成登录后再点击继续');
                  return;
                }
                if (/安全验证|拖动滑块|完成拼图|请输入验证码/.test(pageText)) {
                  report('need_user', '检测到安全验证/验证码，请手动完成后点击继续');
                  return;
                }

                // 2. Helper to set React/Vue controlled input value
                const setNativeValue = (el, val) => {
                  const proto = el.tagName === 'TEXTAREA'
                    ? window.HTMLTextAreaElement.prototype
                    : window.HTMLInputElement.prototype;
                  const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
                  if (setter) {
                    setter.call(el, val);
                  } else {
                    el.value = val;
                  }
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                };

                // 3. Locate title & content editor elements (prefer semantic placeholders / roles)
                const titleInput = Array.from(document.querySelectorAll('input[type="text"], input:not([type]), textarea'))
                  .find(el => {
                    const ph = (el.getAttribute('placeholder') || '') + (el.getAttribute('aria-label') || '');
                    return /章节名|章节标题|标题/.test(ph);
                  });

                const editor = Array.from(document.querySelectorAll('[contenteditable="true"], textarea'))
                  .find(el => {
                    if (el === titleInput) return false;
                    const ph = (el.getAttribute('placeholder') || '') + (el.getAttribute('data-placeholder') || '');
                    return /正文|开始创作|输入/.test(ph) || el.getAttribute('contenteditable') === 'true';
                  });

                if (!titleInput || !editor) {
                  // Check if we are on chapter list and can click "新建章节"
                  const buttons = Array.from(document.querySelectorAll('button, a, [role="button"]'));
                  const newBtn = buttons.find(b => {
                    const t = (b.innerText || '').trim();
                    return /^(新建章节|写新章节|创建章节|新增章节)$/.test(t);
                  });
                  if (newBtn) {
                    // Duplicate check against visible list items
                    const normTitle = (data.title || '').trim();
                    if (normTitle && pageText.includes(normTitle)) {
                      report('skipped_duplicate', '当前章节列表中已检测到同名标题：' + normTitle);
                      return;
                    }
                    newBtn.click();
                    report('retryable_error', '已自动点击「新建章节」，等待编辑器加载后重试');
                    return;
                  }
                  report('need_user', '未找到章节标题或正文输入框，请手动进入目标作品的「新建章节」编辑页后点击继续');
                  return;
                }

                // 4. Fill title and body without modifying punctuation/paragraphs
                titleInput.focus();
                setNativeValue(titleInput, data.title || '');

                editor.focus();
                if (editor.getAttribute('contenteditable') === 'true') {
                  editor.innerHTML = '';
                  const lines = (data.body || '').split('\n');
                  lines.forEach(line => {
                    const p = document.createElement('p');
                    p.textContent = line.length === 0 ? '\u200B' : line;
                    editor.appendChild(p);
                  });
                  editor.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText' }));
                } else {
                  setNativeValue(editor, data.body || '');
                }

                // 5. Handle Save Draft button ONLY (hard-block any publish/review button)
                const forbidden = /(立即发布|确认发布|定时发布|提交审核|公开发布|^发布$)/;
                const actionButtons = Array.from(document.querySelectorAll('button, [role="button"], a'));
                const saveDraftBtn = actionButtons.find(btn => {
                  const text = (btn.innerText || btn.textContent || '').trim();
                  if (!text || forbidden.test(text)) return false;
                  return /(存草稿|保存草稿|保存为草稿|^保存$)/.test(text);
                });

                if (!saveDraftBtn) {
                  report('need_user', '已填充标题与正文，但未定位到安全的「存草稿」按钮，请手动核对保存');
                  return;
                }

                setTimeout(() => {
                  saveDraftBtn.click();
                  setTimeout(() => {
                    const afterText = (document.body && document.body.innerText) ? document.body.innerText : '';
                    if (/安全验证|拖动滑块|验证码/.test(afterText)) {
                      report('need_user', '保存草稿触发安全验证，请手动完成');
                    } else if (/已保存|保存成功|存草稿成功|草稿已保存/.test(afterText)) {
                      report('saved_draft', '网页已提示保存草稿成功');
                    } else {
                      report('need_user', '已点击保存草稿按钮，但未检测到“保存成功”提示，请确认草稿已保存后点击继续');
                    }
                  }, 1800);
                }, 400);
              } catch (e) {
                report('retryable_error', '脚本执行异常: ' + (e && e.message ? e.message : String(e)));
              }
            })();
        """.trimIndent()
    }
}
