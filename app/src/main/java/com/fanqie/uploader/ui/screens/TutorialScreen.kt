package com.fanqie.uploader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fanqie.uploader.ui.components.SectionHeader
import com.fanqie.uploader.ui.components.SoftCard

@Composable
fun TutorialScreen() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            SectionHeader(
                title = "使用教程与安全说明",
                subtitle = "仅使用一部安卓手机，安全将整本小说批量保存至番茄草稿箱"
            )
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("一、快速开始（4 步）", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "1. 点击「导入」，选择整本 TXT / Markdown / DOCX 文件，或一次性多选散装章节文件。\n" +
                            "2. 在「章节」页检查自动识别结果、异常提示（空章/重复/缺号/乱码），可编辑、排序或指定上传范围。\n" +
                            "3. 进入「上传」页，推荐使用「官方网页辅助」模式打开番茄作家官方网页，亲自登录后进入目标作品。\n" +
                            "4. 确认目标作品名称与 AI 创作声明策略后点击「开始批量保存草稿」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("二、双模式说明与真实可行性", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "• 官方网页辅助（推荐）：直接在应用内加载 fanqienovel.com 作家后台网页，定位可见表单元素并点击「保存草稿」。稳定性较高，且与平台规则一致。\n" +
                            "• 作家助手无障碍：面向本机番茄作家助手（com.bytedance.writer_assistant_flutter）。由于当前官方版本为 Flutter 架构，部分界面控件可能不暴露标准 View ID。若遇到无法识别输入框，会自动暂停并提示改用官方网页模式，或导出节点快照核对。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("三、隐私与合规承诺", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "• 100% 本地文件处理：所有小说正文均分片存储在手机私有目录，不上传至任何第三方服务器。\n" +
                            "• 不收集账号密码、Cookie 或 Token；不使用未经授权的私有接口。\n" +
                            "• 不绕过验证码、安全验证或风控；遇到弹窗立即暂停并通知你本人处理。\n" +
                            "• 默认仅保存草稿，代码级拦截一切「发布 / 立即发布 / 提交审核」按钮，绝不擅自公开发布。\n" +
                            "• AI 创作声明必须由作者本人如实选择。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("四、权限说明", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "• 网络权限（INTERNET）：仅用于加载官方番茄作家网页。\n" +
                            "• 悬浮窗权限（SYSTEM_ALERT_WINDOW）：仅在上传任务运行且切换到其他应用时显示「暂停 / 停止」小胶囊。\n" +
                            "• 通知权限（POST_NOTIFICATIONS）：任务完成或遇到验证码/异常暂停时及时提醒。\n" +
                            "• 无障碍服务：仅在你主动开启且切换「作家助手无障碍」模式时使用，作用域严格限制为番茄作家助手包名。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(18.dp)) }
    }
}
