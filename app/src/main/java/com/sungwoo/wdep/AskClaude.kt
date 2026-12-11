package com.sungwoo.wdep

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast

/** 오늘 점검 한 단계를 Claude 앱으로 보내서 질문·지적만 받는다 */
object AskClaude {
    private const val CLAUDE_PKG = "com.anthropic.claude"

    data class Draft(
        val want: String, val needs: Collection<String>,
        val doing: String, val thinking: String, val feeling: String, val body: String,
        val evalChoice: String, val evalReason: String,
        val plan: String, val planWhen: String, val samicChecked: Collection<String>,
    )

    private val STEP_NAME = mapOf("W" to "W(원하는 것)", "D" to "D(지금 하는 행동, 전체행동)", "E" to "E(자기평가)", "P" to "P(계획)")

    private val STEP_CHECK = mapOf(
        "W" to "원하는 것이 구체적인지(무엇을, 언제), 남이 아니라 내가 원하는 것인지, 고른 욕구(생존·사랑·힘·자유·재미)가 원하는 것과 맞는지",
        "D" to "바라는 행동이 아니라 실제로 하고 있는 행동을 썼는지, 앞바퀴(행동하기·생각하기)와 뒷바퀴(느끼기·생리 반응)를 구분해서 썼는지",
        "E" to "평가를 내가 직접 했는지, 그 이유가 W(원하는 것)와 이어지는지. 평가를 대신 내려 주지는 마",
        "P" to "계획이 SAMIC3(단순한가, 달성 가능한가, 측정 가능한가, 바로 할 수 있나, 내가 정했나, 내가 통제할 수 있나, 꾸준히 할 수 있나, 약속하고 지킬 건가) 중 어디가 약한지",
    )

    fun buildPrompt(step: String, d: Draft): String {
        fun v(s: String) = s.ifBlank { "(아직 안 씀)" }
        val current = when (step) {
            "W" -> d.want; "D" -> d.doing + d.thinking + d.feeling + d.body
            "E" -> d.evalChoice + d.evalReason; else -> d.plan
        }
        return buildString {
            appendLine("나는 현실치료의 WDEP로 내 생활을 점검하고 있어. 지금은 ${STEP_NAME[step]} 단계야.")
            appendLine()
            appendLine("[지금까지 내가 쓴 것]")
            appendLine("- W 원하는 것: ${v(d.want)}")
            appendLine("- 그 밑의 욕구: ${d.needs.joinToString(", ").ifBlank { "(아직 안 고름)" }}")
            appendLine("- D 행동하기: ${v(d.doing)}")
            appendLine("- D 생각하기: ${v(d.thinking)}")
            appendLine("- D 느끼기: ${v(d.feeling)}")
            appendLine("- D 생리 반응: ${v(d.body)}")
            appendLine("- E 자기평가: ${v(d.evalChoice)} / 이유: ${v(d.evalReason)}")
            appendLine("- P 계획: ${v(d.plan)} / 언제: ${v(d.planWhen)}")
            if (d.samicChecked.isNotEmpty()) appendLine("- 내가 체크한 SAMIC3: ${d.samicChecked.joinToString(", ")}")
            appendLine()
            appendLine("[도와주는 방법]")
            appendLine("- 대신 써 주거나 고쳐 주지 마. 고치는 건 내가 할게.")
            if (current.isBlank()) {
                appendLine("- 이 단계는 아직 비어 있어. 무엇을 쓸지 떠올릴 수 있게 생각해 볼 질문만 2~3개 줘.")
            } else {
                appendLine("- 이 단계에서 내가 쓴 답 중 막연하거나 빠진 곳만 짚어 줘.")
                appendLine("- 그다음 스스로 답해 볼 질문을 2~3개 줘.")
            }
            appendLine("- 이 단계에서 볼 기준: ${STEP_CHECK[step]}")
            appendLine("- 중학생도 알 수 있게 쉽고 짧게, 비유 없이 말해 줘.")
        }
    }

    fun send(ctx: Context, step: String, d: Draft) = share(ctx, "WDEP 점검", buildPrompt(step, d))

    /**
     * 글을 Claude 앱의 입력창으로 넘긴다. 보내기는 사용자가 직접 누른다 (자동으로 보내지 않음).
     * Claude 앱이 없으면 복사해 두고 공유할 앱을 고르게 한다.
     */
    fun share(ctx: Context, label: String, text: String) {
        // 혹시 앱으로 안 넘어가도 붙여 넣을 수 있게 복사해 둔다
        ctx.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(label, text))
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try {
            ctx.startActivity(Intent(share).setPackage(CLAUDE_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            val launch = ctx.packageManager.getLaunchIntentForPackage(CLAUDE_PKG)
            if (launch != null) {
                ctx.startActivity(launch)
                Toast.makeText(ctx, "내용을 복사해 뒀어요. Claude 대화창에 붙여 넣어 주세요.", Toast.LENGTH_LONG).show()
            } else {
                ctx.startActivity(Intent.createChooser(share, "보낼 앱 고르기").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
