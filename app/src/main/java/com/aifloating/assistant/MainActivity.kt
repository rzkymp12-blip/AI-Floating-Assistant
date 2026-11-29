package com.aifloating.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(
    val text: String,
    val fromUser: Boolean,
    val imageBase64: String? = null,
    val imageMimeType: String = "image/png"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AssistantScreen() }
    }

    @Composable
    private fun AssistantScreen() {
        val prefs = remember { getSharedPreferences("assistant_settings", MODE_PRIVATE) }
        val messages = remember {
            mutableStateListOf(
                ChatMessage("Halo! Aku AI Floating Assistant. Pilih OpenAI GPT atau Gemini dan masukkan API Key di Pengaturan untuk mulai ngobrol.", false)
            )
        }
        var input by remember { mutableStateOf("") }
        var provider by remember { mutableStateOf(prefs.getString("ai_provider", "openai").orEmpty()) }
        var openAiKey by remember { mutableStateOf(prefs.getString("openai_key", "").orEmpty()) }
        var geminiKey by remember { mutableStateOf(prefs.getString("gemini_key", "").orEmpty()) }
        var openAiKeyDraft by remember { mutableStateOf(openAiKey) }
        var geminiKeyDraft by remember { mutableStateOf(geminiKey) }
        val apiKey = if (provider == "openai") openAiKey else geminiKey
        var showSettings by remember { mutableStateOf(apiKey.isBlank()) }
        var listening by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var speakReplies by remember { mutableStateOf(true) }
        var status by remember { mutableStateOf(if (apiKey.isBlank()) "Tambahkan OpenAI API Key di Pengaturan" else "${if (provider == "openai") "OpenAI GPT" else "Gemini"} siap digunakan") }
        val ttsState = remember { mutableStateOf<TextToSpeech?>(null) }
        val recognizerState = remember { mutableStateOf<SpeechRecognizer?>(null) }

        DisposableEffect(Unit) {
            val tts = TextToSpeech(this@MainActivity) { result ->
                if (result == TextToSpeech.SUCCESS) {
                    val voiceResult = ttsState.value?.setLanguage(Locale("id", "ID"))
                    ttsState.value?.setSpeechRate(0.94f)
                    ttsState.value?.setPitch(1.12f)
                    if (voiceResult == TextToSpeech.LANG_MISSING_DATA || voiceResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        status = "Paket suara Indonesia belum tersedia di Android"
                    }
                }
            }
            ttsState.value = tts
            onDispose {
                ttsState.value?.stop()
                ttsState.value?.shutdown()
                recognizerState.value?.destroy()
            }
        }

        fun sendMessage(raw: String) {
            val sent = raw.trim()
            if (sent.isEmpty() || busy) return
            if (apiKey.isBlank()) {
                showSettings = true
                status = "Tambahkan ${if (provider == "openai") "OpenAI" else "Gemini"} API Key terlebih dahulu"
                return
            }
            messages.add(ChatMessage(sent, true))
            input = ""
            busy = true
            val wantsImage = provider == "gemini" && GeminiApi.isImageRequest(sent)
            status = if (wantsImage) "Membuat gambar dengan Gemini..." else "Menghubungi ${if (provider == "openai") "OpenAI GPT" else "Gemini"}..."
            lifecycleScope.launch {
                try {
                    if (wantsImage) {
                        val generated = GeminiApi.generateImage(apiKey, sent)
                        messages.add(ChatMessage(
                            generated.text.ifBlank { "Gambar berhasil dibuat." },
                            false,
                            generated.imageBase64,
                            generated.mimeType
                        ))
                        status = "Gambar berhasil dibuat"
                        if (speakReplies) ttsState.value?.speak("Gambar berhasil dibuat.", TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                    } else {
                        val answer = if (provider == "openai") OpenAiApi.reply(apiKey, messages.toList()) else GeminiApi.reply(apiKey, messages.toList())
                        messages.add(ChatMessage(answer, false))
                        status = "${if (provider == "openai") "OpenAI GPT" else "Gemini"} online • siap"
                        if (speakReplies) ttsState.value?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                    }
                } catch (e: Exception) {
                    val message = e.message ?: "Terjadi kesalahan jaringan."
                    messages.add(ChatMessage(message, false))
                    status = "Gagal menghubungi AI"
                } finally {
                    busy = false
                }
            }
        }

        val audioPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            status = if (granted) "Izin mikrofon aktif. Tekan dan tahan tombol mikrofon untuk bicara."
            else "Izin mikrofon belum diberikan"
        }

        val cameraLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicturePreview()
        ) { bitmap ->
            status = if (bitmap != null) "Foto diambil. Analisis gambar AI akan ditambahkan pada tahap berikutnya." else "Kamera ditutup"
            if (bitmap != null) messages.add(ChatMessage("Foto berhasil diambil. Analisis gambar belum aktif pada versi ini.", false))
        }

        MaterialTheme {
            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101426)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF101426), Color(0xFF29204F))))
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("AI FLOATING", color = Color.White, fontSize = 23.sp)
                            Text("${if (provider == "openai") "OPENAI GPT" else "GEMINI"} • ONLINE ASSISTANT", color = Color(0xFFBBAAFF), fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            openAiKeyDraft = openAiKey
                            geminiKeyDraft = geminiKey
                            showSettings = !showSettings
                        }) { Text("Pengaturan", color = Color(0xFFCEBFFF)) }
                    }

                    if (showSettings) {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF252942)), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("Pilih mesin AI", color = Color.White)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        provider = "openai"
                                        prefs.edit().putString("ai_provider", provider).apply()
                                        status = if (openAiKey.isBlank()) "Masukkan OpenAI API Key" else "OpenAI GPT siap digunakan"
                                    }) { Text(if (provider == "openai") "✓ OpenAI GPT" else "OpenAI GPT") }
                                    Button(onClick = {
                                        provider = "gemini"
                                        prefs.edit().putString("ai_provider", provider).apply()
                                        status = if (geminiKey.isBlank()) "Masukkan Gemini API Key" else "Gemini siap digunakan"
                                    }) { Text(if (provider == "gemini") "✓ Gemini" else "Gemini") }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("OpenAI API Key", color = Color.White)
                                OutlinedTextField(
                                    value = openAiKeyDraft,
                                    onValueChange = { openAiKeyDraft = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("OpenAI API Key") },
                                    placeholder = { Text("Tempel API Key dari platform.openai.com") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true
                                )
                                Text("Gemini API Key (opsional)", color = Color.White)
                                OutlinedTextField(
                                    value = geminiKeyDraft,
                                    onValueChange = { geminiKeyDraft = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("Gemini API Key") },
                                    placeholder = { Text("Tempel API Key dari Google AI Studio") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        openAiKey = openAiKeyDraft.trim()
                                        geminiKey = geminiKeyDraft.trim()
                                        prefs.edit()
                                            .putString("openai_key", openAiKey)
                                            .putString("gemini_key", geminiKey)
                                            .putString("ai_provider", provider)
                                            .apply()
                                        status = if (apiKey.isBlank()) "API Key untuk mesin AI terpilih belum diisi" else "Pengaturan AI tersimpan di perangkat"
                                        showSettings = false
                                    }) { Text("Simpan") }
                                    TextButton(onClick = { showSettings = false }) { Text("Tutup", color = Color.White) }
                                }
                                Text("Kunci disimpan di penyimpanan privat aplikasi. Untuk aplikasi publik, API Key sebaiknya diamankan melalui server backend; jangan bagikan APK yang memakai kunci pribadi.", color = Color(0xFFB8B5C9), fontSize = 10.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Text(status, color = Color(0xFFB8B5C9), fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages) { message ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(0.92f),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = if (message.fromUser) Color(0xFF6650C8) else Color(0xFF252942))
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        if (message.text.isNotBlank()) {
                                            Text(message.text, color = Color.White, fontSize = 14.sp)
                                        }
                                        if (!message.imageBase64.isNullOrBlank()) {
                                            val bitmap = remember(message.imageBase64) {
                                                runCatching {
                                                    val bytes = Base64.decode(message.imageBase64, Base64.DEFAULT)
                                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                }.getOrNull()
                                            }
                                            if (bitmap != null) {
                                                Spacer(Modifier.height(8.dp))
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = "Gambar hasil Gemini",
                                                    modifier = Modifier.fillMaxWidth().height(260.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else Text("Gambar diterima tetapi gagal ditampilkan.", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Tulis pesan...", color = Color.Gray) },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendMessage(input) }),
                        maxLines = 4
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .pointerInput(busy) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        if (busy) {
                                            status = "Tunggu sampai AI selesai menjawab"
                                        } else if (ContextCompat.checkSelfPermission(
                                                this@MainActivity,
                                                Manifest.permission.RECORD_AUDIO
                                            ) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                        } else {
                                            listening = true
                                            status = "Mendengarkan... bicara sekarang, lalu lepaskan"
                                            startListening(
                                                onText = { recognized ->
                                                    listening = false
                                                    status = "Ucapan dikenali: mengirim ke Gemini..."
                                                    sendMessage(recognized)
                                                },
                                                onStatus = { message ->
                                                    status = message
                                                    if (message.startsWith("Suara gagal") ||
                                                        message == "Tidak ada ucapan yang dikenali"
                                                    ) listening = false
                                                },
                                                onRecognizer = { recognizerState.value = it }
                                            )
                                            waitForUpOrCancellation()
                                            recognizerState.value?.stopListening()
                                            listening = false
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(28.dp),
                            color = if (listening) Color(0xFFB33D58) else Color(0xFF5140A5)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(if (listening) "🎙 Lepaskan untuk kirim" else "🎙 Tekan & tahan", color = Color.White)
                            }
                        }

                        Button(
                            onClick = { sendMessage(input) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7657FF))
                        ) { Text(if (busy) "Tunggu..." else "Kirim") }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { speakReplies = !speakReplies }) {
                            Text(if (speakReplies) "🔊 Suara aktif" else "🔇 Suara mati", color = Color(0xFFCEBFFF), fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            ttsState.value?.stop()
                            status = "Suara dihentikan"
                        }) { Text("Stop suara", color = Color(0xFFCEBFFF), fontSize = 11.sp) }
                    }
                }
            }
        }
    }

    private fun startListening(
        onText: (String) -> Unit,
        onStatus: (String) -> Unit,
        onRecognizer: (SpeechRecognizer) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            onStatus("Pengenal suara tidak tersedia di perangkat")
            return
        }
        // Use the system recognition service; on-device recognizers may lack Indonesian language data.
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        onRecognizer(recognizer)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onStatus("Silakan bicara") }
            override fun onBeginningOfSpeech() { onStatus("Mendengarkan...") }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onStatus("Memproses suara...") }
            override fun onError(error: Int) {
                val detail = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "masalah audio/mikrofon"
                    SpeechRecognizer.ERROR_CLIENT -> "perekaman terhenti"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "izin mikrofon ditolak"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "koneksi layanan pengenal suara"
                    SpeechRecognizer.ERROR_NO_MATCH -> "ucapan tidak tertangkap; coba bicara lebih dekat dan jelas"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "layanan suara masih sibuk; coba lagi"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "tidak ada ucapan terdeteksi"
                    else -> "kesalahan pengenal suara (kode $error)"
                }
                onStatus("Suara gagal dikenali: $detail")
            }
            override fun onResults(results: Bundle?) {
                val result = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!result.isNullOrBlank()) onText(result)
                else onStatus("Tidak ada ucapan yang dikenali. Coba tahan tombol sampai selesai bicara.")
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)
    }
}
