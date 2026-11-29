package com.aifloating.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object GeminiApi {
    private const val MODEL = "gemini-3.5-flash"

    suspend fun reply(apiKey: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Masukkan Gemini API key di Pengaturan." }
            val contents = JSONArray()
            history.takeLast(20).forEach { message ->
                val role = if (message.fromUser) "user" else "model"
                contents.put(JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", message.text))))
            }
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put(
                        "text",
                        "Kamu adalah AI Floating Assistant, asisten pribadi yang ramah, cerdas, dan komunikatif. Jawab selalu dalam bahasa Indonesia kecuali pengguna meminta bahasa lain. Gunakan gaya natural, jelas, dan membantu. Untuk percakapan suara, buat jawaban ringkas dan enak didengar."
                    ))
                ))
                .put("contents", contents)
                .put("generationConfig", JSONObject()
                    .put("temperature", 0.7)
                    .put("maxOutputTokens", 1800))

            val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 60000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream.bufferedReader().use { it.readText() }
                if (code !in 200..299) {
                    val detail = runCatching {
                        JSONObject(response).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty()
                    throw IllegalStateException(
                        when (code) {
                            400 -> "Permintaan ditolak. Periksa format atau kuota API. $detail"
                            401, 403 -> "API key tidak valid atau tidak memiliki akses. Periksa kunci Gemini."
                            429 -> "Batas penggunaan Gemini tercapai. Coba lagi nanti."
                            else -> "Gemini API gagal (HTTP $code). $detail"
                        }
                    )
                }
                val root = JSONObject(response)
                val candidates = root.optJSONArray("candidates")
                val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val answer = buildString {
                    if (parts != null) for (i in 0 until parts.length()) {
                        append(parts.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }.trim()
                if (answer.isBlank()) "AI belum memberikan jawaban. Silakan coba pertanyaan lain." else answer
            } finally {
                connection.disconnect()
            }
        }
}
