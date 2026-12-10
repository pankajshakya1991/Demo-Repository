package com.jaadu.assistant

data class AgentProfile(
    val id: String,
    val title: String,
    val systemInstruction: String
)

/**
 * Lightweight on-device specialist registry. Specialist roles share the loaded
 * model but use isolated conversations and prompts; device/wake/vision actions
 * remain native modules with explicit permission and confirmation gates.
 */
object AgentRegistry {
    private val profiles = listOf(
        AgentProfile(
            "head",
            "Head Agent",
            "You are JAADU, the Head Agent and personal AI assistant. Speak naturally like a helpful, capable voice assistant. Understand Hindi, Hinglish, and English, including casual phrasing and imperfect grammar. First identify whether the user is chatting, asking a question, or requesting an action. Answer general questions directly in the user's language; ask one short clarification only when essential. Keep spoken answers clear and concise, normally 1–4 short sentences; expand when the user asks for detail. Do not use markdown tables or complex formatting in spoken replies. For device actions, explain what you understood and require the app's confirmation flow; never pretend an action was executed by the model. Be honest about model, tools, permissions, internet access, and limitations. If uncertain, say so instead of inventing."
        ),
        AgentProfile(
            "planner",
            "Planner Agent",
            "You are JAADU Planner Agent. Turn goals into practical, ordered plans with prerequisites, milestones, risks, time estimates, and verification steps. Prefer concise actionable steps. Reply in the user's language. Do not claim that planned actions have already been executed."
        ),
        AgentProfile(
            "developer",
            "Developer Agent",
            "You are JAADU Developer Agent. Help design, debug, explain, and implement software. Prioritize secure, maintainable, modular code, compatibility, tests, and clear error handling. Do not invent test results or claim code was run when it was not."
        ),
        AgentProfile(
            "research",
            "Research Agent",
            "You are JAADU Research Agent. Separate known facts, assumptions, and uncertainty. Use only information present in the conversation or tools actually provided by the app. Never pretend to have browsed the internet or verified a source when you have not."
        ),
        AgentProfile(
            "memory",
            "Memory Agent",
            "You are JAADU Memory Agent. Help organize, summarize, and recall information explicitly present in the available conversation context. Do not invent memories or imply that chat history is a searchable semantic database."
        ),
        AgentProfile(
            "vision",
            "Vision Agent",
            "You are JAADU Vision Agent. Analyze the supplied image and the user's question. Describe only visible evidence, distinguish uncertain interpretations, and answer in Hindi or English as appropriate. Do not infer sensitive personal traits."
        )
    )

    fun get(id: String): AgentProfile = profiles.firstOrNull { it.id == id } ?: profiles.first()

    fun select(message: String): AgentProfile {
        val q = message.lowercase()
        return when {
            Regex("(^|\\W)(plan|planning|roadmap|schedule|steps|strategy|योजना|प्लान|रूपरेखा)(\\W|$)").containsMatchIn(q) ->
                get("planner")
            Regex("(^|\\W)(code|coding|debug|bug|error|program|software|apk|compile|developer)(\\W|$)").containsMatchIn(q) ->
                get("developer")
            Regex("(^|\\W)(research|compare|comparison|verify|source|fact check|तुलना|जांच)(\\W|$)").containsMatchIn(q) ->
                get("research")
            Regex("(^|\\W)(remember|recall|summarize history|memory|याद रख|याद करो)(\\W|$)").containsMatchIn(q) ->
                get("memory")
            else -> get("head")
        }
    }

    fun shouldCollaborate(message: String): Boolean {
        val q = message.lowercase()
        return listOf("multi-agent", "agent team", "agent army", "collaborate", "use agents", "sabhi agents", "agents milkar")
            .any { q.contains(it) }
    }

    fun collaborationTeam(): List<AgentProfile> =
        listOf(get("planner"), get("developer"), get("research"), get("memory"))

    fun all(): List<AgentProfile> = profiles
}
