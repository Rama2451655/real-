package com.meghna.assistant

class MeghnaLanguageState {

    var activeLanguage: String = "te"
        private set

    private val startEnglishRegex = Regex(
        pattern = """\blet'?s\s+start\s+speaking\s+english\b|\bstart\s+speaking\s+english\b|\bspeak\s+(?:in\s+)?english\b|\benglish\s+(?:lo\s+)?(?:matladu|cheppu)\b""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val startTeluguRegex = Regex(
        pattern = """\blet'?s\s+start\s+speaking\s+telugu\b|\bstart\s+speaking\s+telugu\b|\bspeak\s+(?:in\s+)?telugu\b|\btelugu\s+(?:lo\s+)?(?:matladu|cheppu)\b|\bdefault\s+language\b""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    data class LanguageDecision(
        val language: String,
        val switchedToEnglish: Boolean,
        val switchedToTelugu: Boolean,
        val confirmationText: String?,
        val isPureLanguageSwitch: Boolean
    )

    fun evaluateUserInput(userText: String): LanguageDecision {
        val cleaned = userText.trim()
        return when {
            startEnglishRegex.containsMatchIn(cleaned) -> {
                activeLanguage = "en"
                val remainder = startEnglishRegex.replace(cleaned, "").trim()
                LanguageDecision(
                    language = "en",
                    switchedToEnglish = true,
                    switchedToTelugu = false,
                    confirmationText = "Sure, let's start speaking in English.",
                    isPureLanguageSwitch = remainder.length < 3
                )
            }
            startTeluguRegex.containsMatchIn(cleaned) -> {
                activeLanguage = "te"
                val remainder = startTeluguRegex.replace(cleaned, "").trim()
                LanguageDecision(
                    language = "te",
                    switchedToEnglish = false,
                    switchedToTelugu = true,
                    confirmationText = "సరే, మనం తెలుగులో మాట్లాడుదాం.",
                    isPureLanguageSwitch = remainder.length < 3
                )
            }
            else -> {
                LanguageDecision(
                    language = activeLanguage,
                    switchedToEnglish = false,
                    switchedToTelugu = false,
                    confirmationText = null,
                    isPureLanguageSwitch = false
                )
            }
        }
    }
}
