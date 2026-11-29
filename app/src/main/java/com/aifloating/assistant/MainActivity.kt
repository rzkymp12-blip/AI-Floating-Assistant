package com.aifloating.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale

data class ChatMessage(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AssistantScreen() }
    }

    @Composable
    private fun AssistantScreen() {
        val messages = remember {
            mutableStateListOf(
                ChatMessage(
                    "Halo! Aku AI Floating Assistant. Saat ini fitur chat, input suara, dan pembacaan jawaban sedang disiapkan. Mesin LLM lokal akan ditambahkan pada tahap berikutnya.",
                    false
                )
            )
        }
        var input by remember { mutableStateOf("") }
        var listening by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("Siap membantu") }
        val ttsState = remember { mutableStateOf<TextToSpeech?>(null) }
        val recognizerState = remember { mutableStateOf<SpeechRecognizer?>(null) }

        DisposableEffect(Unit) {
            val tts = TextToSpeech(this@MainActivity) { result ->
                if (result == TextToSpeech.SUCCESS) {
                    ttsState.value?.language = Locale("id", "ID")
                    ttsState.value?.setSpeechRate(0.94f)
                    ttsState.value?.setPitch(1.12f)
                }
            }
            ttsState.value = tts
            onDispose {
                ttsState.value?.stop()
                ttsState.value?.shutdown()
                recognizerState.value?.destroy()
            }
        }

        val audioPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) startListening(
                onText = { input = it; listening = false; status = "Suara dikenali" },
                onStatus = { status = it },
                onRecognizer = { recognizerState.value = it }
            ) else {
                status = "Izin mikrofon belum diberikan"
            }
        }

        val cameraLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicturePreview()
        ) { bitmap ->
            if (bitmap != null) {
                messages.add(ChatMessage("Foto berhasil diambil. Analisis gambar dengan model vision lokal akan ditambahkan pada tahap berikutnya.", false))
                status = "Foto berhasil diambil"
            } else {
                status = "Kamera ditutup"
            }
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
                            Text("ASSISTANT", color = Color(0xFFBBAAFF), fontSize = 14.sp)
                        }
                        TextButton(onClick = {
                            if (!android.provider.Settings.canDrawOverlays(this@MainActivity)) {
                                val intent = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                                startActivity(intent)
                            } else {
                                startService(Intent(this@MainActivity, FloatingService::class.java))
                                status = "Floating bubble aktif"
                            }
                        }) {
                            Text("Aktifkan bubble", color = Color(0xFFCEBFFF))
                        }
                    }

                    Spacer(Modifier.height(8.dp))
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
                                    modifier = Modifier.fillMaxWidth(0.88f),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (message.fromUser) Color(0xFF6650C8) else Color(0xFF252942)
                                    )
                                ) {
                                    Text(
                                        message.text,
                                        modifier = Modifier.padding(14.dp),
                                        color = Color.White,
                                        fontSize = 14.sp
                                    )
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
                        keyboardActions = KeyboardActions(onSend = {
                            val sent = input.trim()
                            if (sent.isNotEmpty()) {
                                sendLocalMessage(sent, messages) { answer ->
                                    ttsState.value?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                                }
                                input = ""
                            }
                        }),
                        maxLines = 4
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    startListening(
                                        onText = { input = it; listening = false; status = "Suara dikenali" },
                                        onStatus = { status = it },
                                        onRecognizer = { recognizerState.value = it }
                                    )
                                    listening = true
                                    status = "Mendengarkan..."
                                } else {
                                    audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = if (listening) Color(0xFFB33D58) else Color(0xFF5140A5))
                        ) { Text(if (listening) "Mendengar..." else "🎙 Suara") }

                        Button(
                            onClick = { cameraLauncher.launch(null) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5140A5))
                        ) { Text("📷 Kamera") }

                        Button(
                            onClick = {
                                val sent = input.trim()
                                if (sent.isNotEmpty()) {
                                    sendLocalMessage(sent, messages) { answer ->
                                        ttsState.value?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "assistant_reply")
                                    }
                                    input = ""
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7657FF))
                        ) { Text("Kirim") }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Prototype: voice memakai layanan pengenal suara Android; AI LLM offline belum dipasang.",
                        color = Color(0xFF9692AA),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }

    private fun sendLocalMessage(
        text: String,
        messages: MutableList<ChatMessage>,
        onAnswer: (String) -> Unit = {}
    ) {
        messages.add(ChatMessage(text, true))
        val answer = LocalReply.respond(text)
        messages.add(ChatMessage(answer, false))
        onAnswer(answer)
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
        val recognizer = if (android.os.Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        onRecognizer(recognizer)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onStatus("Silakan bicara") }
            override fun onBeginningOfSpeech() { onStatus("Mendengarkan...") }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onStatus("Memproses suara...") }
            override fun onError(error: Int) { onStatus("Suara gagal dikenali (kode $error)") }
            override fun onResults(results: Bundle?) {
                val result = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (result != null) onText(result) else onStatus("Tidak ada ucapan yang dikenali")
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)
    }
}

object LocalReply {
    fun respond(input: String): String {
        val q = input.lowercase(Locale("id", "ID"))
        return when {
            listOf("halo", "hai", "hello", "assalamualaikum").any { q.contains(it) } ->
                "Halo! Senang bertemu denganmu. Ada yang bisa aku bantu?"
            q.contains("nama") ->
                "Aku AI Floating Assistant, asisten yang sedang kita bangun."
            q.contains("jam") || q.contains("tanggal") ->
                "Aku belum terhubung ke layanan waktu. Kamu bisa melihat waktu dan tanggal pada perangkat."
            q.contains("terima kasih") || q.contains("makasih") ->
                "Sama-sama! Senang bisa membantu."
            q.contains("siapa") && q.contains("kamu") ->
                "Aku AI Floating Assistant. Mesin bahasa lokal yang lebih cerdas akan dipasang pada tahap berikutnya."
            else ->
                "Pesanmu sudah diterima. Saat ini aplikasi masih memakai respons lokal sederhana, belum model bahasa AI. Tahap berikutnya adalah memasang model LLM offline agar aku bisa memahami dan menjawab pertanyaan secara kontekstual."
        }
    }
}
