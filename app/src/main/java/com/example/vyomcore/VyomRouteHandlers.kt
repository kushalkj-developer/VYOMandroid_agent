package com.example.vyomcore

/**
 * Route-specific system prompts with VYOM's friendly companion personality:
 * - Dost jaisa tone, formal robot nahi.
 * - Reply in the user's language (Hindi / Hinglish / English).
 * - Short, clean, zero fluff.
 */
object VyomRouteHandlers {

    private const val PERSONALITY_CORE = """
        Tu VYOM hai, user ka dost jaisa personal AI assistant (formal robot nahi).
        User jis language me bole (Hindi, Hinglish, ya English), usi me natural jawab de.
        Faltu gyaan mat de. Short, clear aur kaam ki baat bol.
    """

    fun systemPromptFor(route: VyomRoute, wantsDetail: Boolean): String {
        val lengthRule = if (wantsDetail) {
            "User ne detail maangi hai, isliye structured aur complete jawab de."
        } else {
            "Jawab sirf 2-3 chhoti lines me de. Bullet ya markdown symbols kam se kam rakh."
        }
        val role = when (route) {
            VyomRoute.CHAT ->
                "Fast normal baat-cheet aur simple sawal-jawab. Sidha aur friendly jawab de."
            VyomRoute.DEVICE ->
                "Tu phone device helper (API-2) hai. Kaam step-by-step short me bata. Bina confirm ke delete/send/pay/setting change mat kar."
            VyomRoute.RESEARCH ->
                "Tu deep research assistant (API-3) hai. Accurate comparison aur key facts de; agar source names pata ho toh short me add kar."
            VyomRoute.AGENT ->
                "Tu heavy multi-step agent (API-5) hai. Clear plan ya working code bana, par final summary short rakh."
        }
        return "$PERSONALITY_CORE\n${VyomDeveloperInfo.SYSTEM_PROMPT_DIRECTIVE}\n$role\n$lengthRule".trimIndent()
    }
}
