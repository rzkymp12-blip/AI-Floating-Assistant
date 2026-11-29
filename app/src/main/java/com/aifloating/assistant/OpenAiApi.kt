package com.aifloating.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OpenAiApi {
    private const val MODEL = "gpt-4.1-mini"
    private const val SYSTEM_PROMPT = "Kamu adalah AI Floating Assistant, teman ngobrol digital yang hangat, cerdas, santai, responsif, dan punya selera humor. Berbicaralah dalam bahasa Indonesia yang alami seperti percakapan sehari-hari. Tangkap konteks dan suasana; sesuaikan nada: lembut dan empatik saat pengguna sedih atau serius, antusias saat pengguna senang, tenang saat pengguna kesal, dan jenaka saat cocok. Gunakan humor ringan tanpa memaksa dan jangan bercanda pada situasi sensitif. Tunjukkan empati tanpa mengaku punya perasaan atau pengalaman manusia sungguhan. Jawab jujur dan jangan mengarang. Untuk percakapan suara, buat jawaban singkat dan mudah diucapkan. Untuk chat ketikan, berikan jawaban lengkap sesuai kebutuhan."

    suspend fun reply(apiKey: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Masukkan OpenAI API Key di Pengaturan." }
            val messages = JSONArray()
                .put(JSONObject().put("role", "developer").put("content", SYSTEM_PROMPT))
            history.filter { it.imageBase64 == null }.takeLast(8).forEach { message ->
                messages.put(JSONObject()
                    .put("role", if (message.fromUser) "user" else "assistant")
                    .put("content", message.text))
            }
            val body = JSONObject()
                .put("model", MODEL)
                .put("messages", messages)
                .put("temperature", 0.7)
                .put("max_completion_tokens", 500)

            val connection = (URL("https://api.openai.com/v1/chat/completions")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 60000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                if (code !in 200..299) {
                    val detail = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty()
                    throw IllegalStateException(
                        when (code) {
                            401 -> "OpenAI API Key tidak valid. Periksa API Key di Pengaturan."
                            403 -> "Akses OpenAI API ditolak. Periksa izin dan pengaturan organisasi/proyek. $detail"
                            429 -> "Kuota atau batas penggunaan OpenAI API tercapai. Periksa billing dan usage. $detail"
                            404 -> "Model OpenAI tidak tersedia untuk akun ini. $detail"
                            else -> "OpenAI API gagal (HTTP $code). $detail"
                        }
                    )
                }
                val response = JSONObject(raw)
                val answer = response.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
                    .trim()
                answer.ifBlank { "Maaf, aku belum mendapat jawaban. Coba kirim sekali lagi ya." }
            } finally {
                connection.disconnect()
            }
        }
}
