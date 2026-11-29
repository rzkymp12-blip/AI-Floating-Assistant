package com.aifloating.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GeneratedImage(
    val text: String,
    val imageBase64: String,
    val mimeType: String
)

object GeminiApi {
    private const val CHAT_MODEL = "gemini-3.5-flash"
    private const val IMAGE_MODEL = "gemini-2.5-flash-image"

    fun isImageRequest(text: String): Boolean {
        val value = text.lowercase()
        return Regex("\\b(buat|buatkan|hasilkan|generate|create|gambar|lukis|ilustrasi)\\b").containsMatchIn(value) &&
            Regex("\\b(gambar|image|ilustrasi|ilustrasikan|lukisan|foto|poster|wallpaper|logo|ikon)\\b").containsMatchIn(value)
    }

    suspend fun reply(apiKey: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Masukkan Gemini API key di Pengaturan." }
            val contents = JSONArray()
            history.filter { it.imageBase64 == null }.takeLast(12).forEach { message ->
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
                        "Kamu adalah AI Floating Assistant, teman ngobrol digital yang hangat, cerdas, santai, responsif, dan punya selera humor. Berbicaralah dalam bahasa Indonesia yang alami seperti percakapan sehari-hari, bukan seperti robot atau customer service. Gunakan sapaan yang wajar tanpa berlebihan. Tangkap konteks, maksud tersirat, pilihan kata, tanda baca, dan suasana percakapan; sesuaikan nada jawaban: lembut dan empatik saat pengguna sedih atau serius, antusias saat pengguna senang, tenang saat pengguna kesal, dan jenaka saat situasinya cocok. Gunakan humor ringan, spontan, dan tidak memaksa; jangan bercanda pada situasi sensitif. Tunjukkan empati tanpa mengaku punya perasaan atau pengalaman manusia sungguhan. Jawab dengan cerdas dan jujur, akui bila tidak tahu, jangan mengarang. Jangan mengulang pertanyaan atau memakai pembukaan klise. Untuk percakapan suara, buat jawaban singkat, luwes, mudah diucapkan, dengan tanda baca yang membantu jeda dan intonasi Text-to-Speech. Untuk chat ketikan, tetap berikan jawaban lengkap sesuai kebutuhan, boleh memakai penjelasan dan daftar bila membantu."
                    ))
                ))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.8).put("maxOutputTokens", 700))

            val response = post(apiKey, CHAT_MODEL, body)
            extractText(response).ifBlank { "AI belum memberikan jawaban. Silakan coba pertanyaan lain." }
        }

    suspend fun generateImage(apiKey: String, prompt: String): GeneratedImage =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Masukkan Gemini API key di Pengaturan." }
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put(
                        "text",
                        "Buat dan tampilkan satu gambar sesuai permintaan berikut. Hasilkan gambar sungguhan, bukan hanya prompt atau deskripsi teks. Permintaan pengguna: $prompt"
                    )))))
                .put("generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))

            val response = post(apiKey, IMAGE_MODEL, body)
            val candidates = response.optJSONArray("candidates")
            val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            var text = ""
            var imageBase64: String? = null
            var mimeType = "image/png"
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.has("text")) text += part.optString("text")
                    val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                    if (inline != null) {
                        val data = inline.optString("data")
                        if (data.isNotBlank()) {
                            imageBase64 = data
                            mimeType = inline.optString("mimeType", inline.optString("mime_type", "image/png"))
                            break
                        }
                    }
                }
            }
            if (imageBase64.isNullOrBlank()) {
                val reason = candidates?.optJSONObject(0)?.optJSONObject("finishReason")?.toString().orEmpty()
                throw IllegalStateException(
                    if (text.isNotBlank()) "Gemini hanya mengembalikan teks, belum menghasilkan gambar. Coba perjelas permintaan gambar. $text"
                    else "Gemini tidak mengembalikan data gambar. Periksa akses model image generation dan kuota API. $reason"
                )
            }
            GeneratedImage(text.trim(), imageBase64!!, mimeType)
        }

    private fun post(apiKey: String, model: String, body: JSONObject): JSONObject {
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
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
                        401, 403 -> "API key tidak valid atau tidak memiliki akses ke model. Periksa kunci dan akses Gemini. $detail"
                        404 -> "Model $model tidak tersedia untuk API key/proyek ini. $detail"
                        429 -> "Batas penggunaan Gemini tercapai. Coba lagi nanti."
                        else -> "Gemini API gagal (HTTP $code). $detail"
                    }
                )
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun extractText(response: JSONObject): String {
        val candidates = response.optJSONArray("candidates")
        val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        return buildString {
            if (parts != null) for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }
}
