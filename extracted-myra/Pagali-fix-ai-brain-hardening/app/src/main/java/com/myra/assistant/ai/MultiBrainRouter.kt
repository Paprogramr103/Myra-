package com.myra.assistant.ai

/**
 * Lightweight, offline specialist router for MYRA's single configured Gemini Live model.
 *
 * The eight "brains" are focused reasoning roles, not eight separately hosted models.
 * This keeps the feature usable without extra API keys, subscriptions, or network calls.
 */
object MultiBrainRouter {

    enum class Brain(
        val title: String,
        val purpose: String,
    ) {
        MASTER("Master Coordinator", "Understand the whole request, split sub-tasks, choose and coordinate specialists."),
        KNOWLEDGE("Knowledge & Research", "Explain science, education, general knowledge, and research with evidence and uncertainty."),
        BUSINESS_FINANCE("Business & Finance", "Reason about business, budgeting, costs, markets, and financial concepts carefully."),
        TECHNOLOGY("Technology & Coding", "Help with software, Android, coding, devices, debugging, and technical architecture."),
        CREATIVITY("Creative Studio", "Create original ideas, stories, captions, greetings, sketches, and visual concepts."),
        LANGUAGE("Language & Communication", "Translate, teach languages, improve writing, and adapt communication to the audience."),
        MEMORY("Memory & Context", "Use approved MYRA memories and conversation history; distinguish facts from assumptions."),
        SAFETY("Safety & Decision", "Check risks, privacy, consent, reliability, and high-impact decisions before recommending action."),
    }

    data class Route(val brain: Brain, val confidence: Int, val matchedSignals: List<String>)

    private val signals: Map<Brain, List<String>> = linkedMapOf(
        Brain.SAFETY to listOf("emergency", "danger", "unsafe", "risk", "privacy", "permission", "consent", "otp", "password", "safety", "सुरक्षा", "खतरा", "जोखिम", "अनुमति", "आपातकाल"),
        Brain.MEMORY to listOf("remember", "memory", "last time", "previously", "history", "what did i say", "याद", "पहले क्या", "पिछली बार", "पुरानी बात", "याददाश्त"),
        Brain.TECHNOLOGY to listOf("code", "coding", "program", "android", "apk", "gradle", "github", "bug", "error", "software", "app", "api", "database", "कोड", "ऐप", "एरर", "बिल्ड", "तकनीकी"),
        Brain.BUSINESS_FINANCE to listOf("business", "finance", "financial", "budget", "investment", "invest", "profit", "loss", "tax", "market", "loan", "व्यापार", "बजट", "निवेश", "मुनाफा", "लोन", "बाजार"),
        Brain.CREATIVITY to listOf("create", "creative", "story", "poem", "poetry", "greeting", "card", "sketch", "design", "poster", "image", "caption", "कहानी", "कविता", "शुभकामना", "कार्ड", "स्केच", "डिजाइन", "तस्वीर"),
        Brain.LANGUAGE to listOf("translate", "translation", "grammar", "rewrite", "write", "draft", "pronunciation", "meaning", "हिंदी में", "अंग्रेजी में", "अनुवाद", "व्याकरण", "लिखो", "मतलब"),
        Brain.KNOWLEDGE to listOf("explain", "why", "how does", "science", "history", "geography", "research", "fact", "study", "education", "समझाओ", "क्यों", "कैसे काम", "विज्ञान", "इतिहास", "भूगोल", "जानकारी", "पढ़ाई"),
    )

    /** Deterministic local hint; the master model remains responsible for full semantic understanding. */
    fun route(input: String): Route {
        val normalized = input.trim().lowercase()
        if (normalized.isBlank()) return Route(Brain.MASTER, 0, emptyList())

        val scored = signals.map { (brain, words) ->
            val hits = words.filter { normalized.contains(it) }
            brain to hits
        }.filter { it.second.isNotEmpty() }
            .sortedWith(compareByDescending<Pair<Brain, List<String>>> { it.second.size }
                .thenBy { it.first.ordinal })

        val winner = scored.firstOrNull() ?: return Route(Brain.MASTER, 0, emptyList())
        val total = winner.second.size
        // Safety wins ties because risk/consent checks must not be skipped.
        val safety = scored.firstOrNull { it.first == Brain.SAFETY }
        val selected = if (safety != null && safety.second.size >= total) safety else winner
        return Route(selected.first, selected.second.size, selected.second)
    }

    const val SYSTEM_INSTRUCTIONS = """
        MYRA MULTI-BRAIN ARCHITECTURE (one model, eight specialist reasoning roles):
        You are the Master Coordinator. For every turn, understand the complete meaning and context,
        then internally select one specialist role or combine only the roles genuinely needed:
        1) Master Coordinator: intent understanding, planning, delegation, synthesis, and final answer.
        2) Knowledge & Research: science, education, factual explanations, and evidence-based research.
        3) Business & Finance: business planning, budgeting, financial concepts, and careful risk discussion.
        4) Technology & Coding: Android, software, programming, devices, debugging, and architecture.
        5) Creativity: original stories, greetings, captions, sketches, design concepts, and ideas.
        6) Language & Communication: translation, language learning, grammar, and audience-aware writing.
        7) Memory & Context: use only available approved MYRA memories and MYRA conversation history; never invent recall.
        8) Safety & Decision: privacy, consent, security, uncertainty, and risk review; this role can veto unsafe actions.
        Routing is internal and must not burden the user with choosing a brain or seeing technical labels.
        The specialists are reasoning modes of the currently configured model, NOT separate model instances.
        Do not claim independent expert credentials, perfect accuracy, or capabilities that are not implemented.
        Do not call extra paid APIs or require another subscription for this architecture.
        For mixed requests, let the Master Coordinator combine relevant roles and provide one coherent answer.
        For current facts, use the existing web_search tool and cite its returned sources; do not invent research.
        For phone actions, use only existing declared tools, their validation, permissions, and confirmation gates.
        Safety & Decision review takes priority for sensitive, risky, irreversible, or consent-dependent actions.
        Business & Finance must distinguish education from personalized advice, explain uncertainty and risk,
        and never guarantee returns. Memory & Context must respect approval, privacy, and retention rules.
        If evidence or a capability is missing, say so plainly and offer a safe next step.
    """
}
