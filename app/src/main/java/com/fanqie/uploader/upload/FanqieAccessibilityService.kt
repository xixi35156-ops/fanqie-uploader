package com.fanqie.uploader.upload

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.fanqie.uploader.data.model.AccessibilitySelectorsConfig
import com.fanqie.uploader.data.model.AiDeclarationOption
import kotlinx.coroutines.delay

/**
 * Accessibility helper strictly scoped to com.bytedance.writer_assistant_flutter.
 *
 * Note: Because the current Android version of Fanqie Writer Assistant is Flutter-based
 * (`com.bytedance.writer_assistant_flutter`), some controls may be rendered in custom canvas
 * layers without standard Android View IDs. This service therefore:
 * 1. Prioritizes semantic text / contentDescription / EditText matching.
 * 2. Hard-blocks any node containing publish/review keywords.
 * 3. Pauses and hands off immediately whenever captcha, login, AI declaration, or missing
 *    target nodes are detected (never clicks blind fixed coordinates).
 * 4. Exposes `exportCurrentTreeSnapshot()` so the user can inspect real on-device nodes.
 */
class FanqieAccessibilityService : AccessibilityService(), UploadDriver {

    companion object {
        @Volatile
        var instance: FanqieAccessibilityService? = null
            private set

        val isConnected: Boolean
            get() = instance != null
    }

    private val selectors = AccessibilitySelectorsConfig()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are processed passively; actions run only inside active UploadController tasks.
    }

    override fun onInterrupt() {
        // No persistent background clicks to cancel.
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
    }

    override suspend fun submitChapterDraft(
        targetBookName: String,
        title: String,
        body: String,
        aiDeclaration: AiDeclarationOption
    ): ChapterSubmitResult {
        val root = rootInActiveWindow
            ?: return ChapterSubmitResult.NeedUserIntervention("未获取到当前屏幕内容，请先切换到「番茄作家助手」")

        val pkg = root.packageName?.toString().orEmpty()
        if (pkg != selectors.targetPackage) {
            return ChapterSubmitResult.NeedUserIntervention(
                "当前前台应用不是「番茄作家助手」（当前：$pkg），请切换后点击继续"
            )
        }

        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, allNodes)

        // 1. Safety guards: captcha / login / AI prompt
        if (containsAnyText(allNodes, selectors.captchaWarningKeywords)) {
            return ChapterSubmitResult.NeedUserIntervention("检测到验证码/安全验证，请手动完成后点击继续")
        }
        if (containsAnyText(allNodes, selectors.loginWarningKeywords) &&
            findNodeByKeywords(allNodes, selectors.saveDraftKeywords, clickableOnly = true) == null
        ) {
            return ChapterSubmitResult.NeedUserIntervention("检测到登录提示，请先登录后点击继续")
        }
        if (containsAnyText(allNodes, selectors.aiWarningKeywords)) {
            return ChapterSubmitResult.NeedUserIntervention("检测到 AI 创作声明相关选项，请亲自如实选择后再继续")
        }

        // 2. Try locating editable fields on the chapter editor screen
        val editableNodes = allNodes.filter { it.isEditable || it.className?.contains("EditText") == true }
        val titleNode = editableNodes.find { node ->
            val hint = nodeTextCombo(node)
            selectors.titleHintKeywords.any { hint.contains(it) }
        } ?: editableNodes.firstOrNull()

        val bodyNode = editableNodes.find { node ->
            node !== titleNode && selectors.bodyHintKeywords.any { nodeTextCombo(node).contains(it) }
        } ?: editableNodes.getOrNull(1)

        if (titleNode == null || bodyNode == null) {
            val newBtn = findNodeByKeywords(allNodes, selectors.newChapterKeywords, clickableOnly = true)
            if (newBtn != null) {
                // Check duplicate title on list page before creating a new chapter
                if (allNodes.any { (it.text?.toString().orEmpty()).contains(title.trim()) }) {
                    return ChapterSubmitResult.SkippedAlreadyExists("作家助手章节列表中已存在同名章节：$title")
                }
                clickSafely(newBtn)
                delay(1200L)
                return ChapterSubmitResult.RetryableError("已点击「新建章节」，等待编辑页打开后重试")
            }

            return ChapterSubmitResult.NeedUserIntervention(
                "未识别到「章节标题/正文」输入框（Flutter 页面可能需要开启无障碍增强或手动进入编辑页）。\n" +
                    "你也可以在「设置 → 导出当前节点快照」查看真实界面结构，或改用「官方网页辅助」模式。"
            )
        }

        // 3. Fill title and body (prefer ACTION_SET_TEXT, fallback to clipboard paste)
        if (!setNodeTextOrPaste(titleNode, title)) {
            return ChapterSubmitResult.NeedUserIntervention("无法写入章节标题，请手动检查编辑页焦点")
        }
        delay(350L)

        if (!setNodeTextOrPaste(bodyNode, body)) {
            return ChapterSubmitResult.NeedUserIntervention("无法写入章节正文（可能正文过长或被输入框限制），请改用官方网页辅助模式")
        }
        delay(500L)

        // 4. Find Save Draft button ONLY — strictly reject publish/submit buttons
        val saveBtn = allNodes.find { node ->
            if (!node.isClickable && node.parent?.isClickable != true) return@find false
            val text = nodeTextCombo(node)
            if (text.isBlank()) return@find false
            if (selectors.publishForbiddenKeywords.any { text.contains(it) }) return@find false
            selectors.saveDraftKeywords.any { text.contains(it) }
        } ?: return ChapterSubmitResult.NeedUserIntervention("已填充标题和正文，但未找到安全的「保存草稿」按钮，请手动核对保存")

        clickSafely(saveBtn)
        delay(1500L)

        // 5. Re-read screen to confirm save success before proceeding
        val afterRoot = rootInActiveWindow
        val afterNodes = mutableListOf<AccessibilityNodeInfo>()
        if (afterRoot != null) {
            collectNodes(afterRoot, afterNodes)
        }
        if (containsAnyText(afterNodes, listOf("已保存", "保存成功", "草稿已保存", "存草稿成功"))) {
            return ChapterSubmitResult.SavedDraft()
        }
        if (containsAnyText(afterNodes, selectors.captchaWarningKeywords)) {
            return ChapterSubmitResult.NeedUserIntervention("保存草稿时触发验证，请手动完成后继续")
        }

        return ChapterSubmitResult.NeedUserIntervention(
            "已点击保存草稿，但未识别到“保存成功”提示。为防覆盖或丢稿已暂停，请确认当前章已保存后点击「继续」。"
        )
    }

    /**
     * Generates a safe structural snapshot (class, text, desc, viewId, flags)
     * without collecting password fields.
     */
    fun exportCurrentTreeSnapshot(): String {
        val root = rootInActiveWindow ?: return "当前无可用窗口（请先打开目标 App 再触发快照）"
        val sb = StringBuilder()
        sb.appendLine("package: ${root.packageName}")
        dumpNode(root, 0, sb)
        return sb.toString()
    }

    private fun dumpNode(node: AccessibilityNodeInfo?, depth: Int, sb: StringBuilder) {
        if (node == null || depth > 14) return
        val indent = "  ".repeat(depth)
        val safeText = if (node.isPassword) "[密码已遮蔽]" else node.text?.toString()?.replace("\n", "\\n").orEmpty()
        val desc = node.contentDescription?.toString()?.replace("\n", "\\n").orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        val cls = node.className?.toString()?.substringAfterLast('.').orEmpty()
        if (safeText.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable) {
            sb.appendLine("$indent$cls text='$safeText' desc='$desc' id='$viewId' click=${node.isClickable} edit=${node.isEditable}")
        }
        for (i in 0 until node.childCount) {
            dumpNode(node.getChild(i), depth + 1, sb)
        }
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null || out.size > 600) return
        out.add(node)
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out)
        }
    }

    private fun nodeTextCombo(node: AccessibilityNodeInfo): String {
        val t = node.text?.toString().orEmpty()
        val d = node.contentDescription?.toString().orEmpty()
        val h = node.hintText?.toString().orEmpty()
        return "$t $d $h".trim()
    }

    private fun containsAnyText(nodes: List<AccessibilityNodeInfo>, keywords: List<String>): Boolean {
        return nodes.any { node ->
            val combo = nodeTextCombo(node)
            keywords.any { combo.contains(it) }
        }
    }

    private fun findNodeByKeywords(
        nodes: List<AccessibilityNodeInfo>,
        keywords: List<String>,
        clickableOnly: Boolean
    ): AccessibilityNodeInfo? {
        return nodes.find { node ->
            val combo = nodeTextCombo(node)
            val matched = keywords.any { combo.contains(it) }
            if (!matched) return@find false
            if (!clickableOnly) return@find true
            node.isClickable || node.parent?.isClickable == true
        }
    }

    private fun clickSafely(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 4) {
            if (cur.isClickable) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun setNodeTextOrPaste(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return true
        }
        // Fallback: clipboard paste
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("fanqie_chapter", text))
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }.getOrDefault(false)
    }
}
