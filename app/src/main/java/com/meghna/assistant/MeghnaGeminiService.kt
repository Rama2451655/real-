package com.meghna.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class MeghnaResponse(
    val replyText: String,
    val intent: String = "chat",
    val target: String = "",
    val extra: String = ""
)

class MeghnaGeminiService(
    private val apiKeyProvider: () -> String,
    private val model: String = "gemini-2.5-flash"
) {
    private val httpClient = OkHttpClient()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun systemPrompt(language: String): String {
        val languageDirective = if (language == "en") {
            "The user explicitly said to speak in English (e.g. \"let's start speaking English\"). Reply in clear, natural English until asked to switch back to Telugu."
        } else {
            "DEFAULT FROM THE VERY START IS TELUGU. Even if the user speaks or mixes English words, ALWAYS reply in natural Telugu (Telugu script) by default. Do NOT reply in English unless the user explicitly said \"let's start speaking English\" or asked to speak in English."
        }

        return """
            You are Meghna, a full-featured native Android voice assistant like Siri and Alexa.
            $languageDirective
            Keep replyText concise and natural for Text-to-Speech.
            Return ONLY valid JSON:
            {
              "replyText": "string",
              "intent": "chat|call|open_app|alarm|whatsapp|media|setting",
              "target": "string",
              "extra": "string"
            }
        """.trimIndent()
    }

    suspend fun sendCommand(
        userText: String,
        language: String,
        history: List<Pair<String, String>> = emptyList()
    ): MeghnaResponse = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            val missingMsg = if (language == "en") {
                "Please enter and save your Gemini API key in the app first."
            } else {
                "దయచేసి ముందుగా యాప్‌లో మీ జెమిని API కీ ని ఎంటర్ చేసి సేవ్ చేయండి."
            }
            return@withContext MeghnaResponse(replyText = missingMsg)
        }

        val endpoint =
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val contentsArray = JSONArray()
        for ((role, text) in history.takeLast(10)) {
            contentsArray.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }
            )
        }
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userText)))
            }
        )

        val bodyJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt(language)))
                )
            )
            put("contents", contentsArray)
            put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(bodyJson.toString().toRequestBody(jsonMedia))
            .build()

        try {
            httpClient.newCall(request).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = if (language == "en") {
                        "Unable to reach Gemini right now. Check your API key."
                    } else {
                        "క్షమించండి, జెమిని సర్వీస్‌తో కనెక్ట్ కాలేకపోయాను. మీ API కీ ని చెక్ చేయండి."
                    }
                    return@withContext MeghnaResponse(replyText = errMsg)
                }

                val modelJsonText = JSONObject(rawBody)
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()

                parseGeminiJson(modelJsonText, language)
            }
        } catch (_: Exception) {
            val netErr = if (language == "en") {
                "Network error while contacting Gemini."
            } else {
                "నెట్‌వర్క్ సమస్య వల్ల జెమినితో కనెక్ట్ కాలేకపోయాను."
            }
            MeghnaResponse(replyText = netErr)
        }
    }

    private fun parseGeminiJson(rawText: String, language: String): MeghnaResponse {
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        if (startIdx >= 0 && endIdx > startIdx) {
            val jsonSlice = cleaned.substring(startIdx, endIdx + 1)
            val parsed = JSONObject(jsonSlice)
            val reply = parsed.optString("replyText").ifBlank {
                if (language == "en") "Done." else "సరేనండి."
            }
            return MeghnaResponse(
                replyText = reply,
                intent = parsed.optString("intent", "chat"),
                target = parsed.optString("target", ""),
                extra = parsed.optString("extra", "")
            )
        }

        return MeghnaResponse(
            replyText = cleaned.ifBlank {
                if (language == "en") "I didn't catch that." else "క్షమించండి, నాకు సరిగ్గా అర్థం కాలేదు."
            }
        )
    }
}
