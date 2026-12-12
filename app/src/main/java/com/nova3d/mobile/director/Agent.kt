package com.nova3d.mobile.director

/** The app implements this to ask the user things (dialogs). Nothing goes online without allowOnline(). */
interface UserGate {
    fun allowOnline(providerName: String, reason: String): Boolean
    /** Return the user's answer, or null if they did not answer (the agent then stops with NEEDS_USER). */
    fun answer(question: String): String?
}

enum class AgentStatus { DONE, NEEDS_USER, FAILED, CANCELLED }

data class AgentResult(
    val status: AgentStatus,
    val rounds: Int,
    val appliedCommands: Int,
    val log: List<String>,
    val question: String?
)

/**
 * plan -> validate -> apply (atomic) -> observe -> fix, up to maxRounds.
 * Online providers are used only if the gate allows it; otherwise the offline fallback is used.
 */
class DirectorAgent(
    private val engine: SceneEngine,
    private val provider: AiProvider,
    private val offlineFallback: AiProvider? = OfflineRuleProvider(),
    private val gate: UserGate,
    private val maxRounds: Int = 4
) {
    fun run(brief: String, context: String = ""): AgentResult {
        val log = ArrayList<String>()
        var active = provider
        if (active.requiresInternet && !gate.allowOnline(active.name, "Brief se scene plan karwana")) {
            val off = offlineFallback ?: return AgentResult(AgentStatus.CANCELLED, 0, 0, listOf("Online ki ijazat nahi mili."), null)
            log += "Online ki ijazat nahi mili; offline mode use ho raha hai."
            active = off
        }
        var currentBrief = brief
        val feedback = ArrayList<String>()
        var applied = 0
        for (round in 1..maxRounds) {
            val req = AiRequest(currentBrief, engine.state.summary(), feedback.toList(), context)
            val raw = try {
                active.plan(req)
            } catch (e: Exception) {
                return AgentResult(AgentStatus.FAILED, round, applied, log + "${active.name} error: ${e.message}", null)
            }
            val plan = PlanParser.parse(raw)
            if (plan.parseError != null) {
                feedback += "Your reply could not be parsed: ${plan.parseError}. Reply with valid JSON only."
                log += "Round $round: parse error (${plan.parseError})"
                continue
            }
            if (plan.invalid.isNotEmpty()) {
                feedback.clear()
                feedback += plan.invalid
                log += "Round $round: ${plan.invalid.size} invalid command(s), retrying"
                continue
            }
            if (plan.askUser != null) {
                val ans = gate.answer(plan.askUser)
                    ?: return AgentResult(AgentStatus.NEEDS_USER, round, applied, log, plan.askUser)
                currentBrief += "\nUser answer to \"${plan.askUser}\": $ans"
                feedback.clear()
                log += "User se pucha: ${plan.askUser}"
                continue
            }
            if (plan.commands.isEmpty()) {
                return if (plan.done || applied > 0) AgentResult(AgentStatus.DONE, round, applied, log, null)
                else AgentResult(AgentStatus.FAILED, round, applied, log + "AI ne koi command nahi diya.", null)
            }
            val r = engine.applyAll(plan.commands)
            if (!r.ok) {
                feedback.clear()
                feedback += "Nothing was applied. ${r.error}"
                log += "Round $round: ${r.error}"
                continue
            }
            applied += plan.commands.size
            feedback.clear()
            log += r.messages
            if (plan.done) return AgentResult(AgentStatus.DONE, round, applied, log, null)
        }
        return if (applied > 0) AgentResult(AgentStatus.DONE, maxRounds, applied, log + "Max rounds tak pohonch gaya.", null)
        else AgentResult(AgentStatus.FAILED, maxRounds, applied, log + "Max rounds mein kuch apply nahi hua.", null)
    }
}
