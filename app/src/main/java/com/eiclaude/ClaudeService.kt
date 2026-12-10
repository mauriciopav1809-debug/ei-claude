package com.eiclaude

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class ClaudeService : Service() {
    companion object {
        @Volatile var isRunning = false
        @Volatile var status = "Parado"
        @Volatile var lastCommand = "-"
        @Volatile var lastReply = "-"
        private const val CH = "eiclaude"
        private const val RATE = 16000
        private const val MODEL = "vosk-model-small-pt-0.3"
    }

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    @Volatile private var listening = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Ei Claude", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notif("Iniciando..."))
        isRunning = true
        tts = TextToSpeech(this) { s ->
            if (s == TextToSpeech.SUCCESS) { tts?.language = Locale("pt", "BR"); ttsReady = true }
        }
        thread { loadModel() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        listening = false
        isRunning = false
        setStatus("Parado")
        tts?.shutdown()
        super.onDestroy()
    }

    private fun notif(t: String): Notification = NotificationCompat.Builder(this, CH)
        .setContentTitle("Ei Claude").setContentText(t)
        .setSmallIcon(android.R.drawable.ic_btn_speak_now).setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun setStatus(t: String) {
        status = t
        try { getSystemService(NotificationManager::class.java).notify(1, notif(t)) } catch (_: Exception) {}
    }

    private fun loadModel() {
        val dir = File(filesDir, MODEL)
        try {
            if (!File(dir, "am").exists()) {
                setStatus("Baixando modelo de voz (uma vez só)...")
                val zip = File(cacheDir, "m.zip")
                URL("https://alphacephei.com/vosk/models/$MODEL.zip").openStream().use { i -> FileOutputStream(zip).use { i.copyTo(it) } }
                ZipInputStream(zip.inputStream()).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val f = File(filesDir, e.name)
                        if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); FileOutputStream(f).use { z.copyTo(it) } }
                        e = z.nextEntry
                    }
                }
                zip.delete()
            }
            model = Model(dir.absolutePath)
            listenWake()
        } catch (e: Exception) {
            setStatus("Erro ao preparar modelo de voz: ${e.message}")
        }
    }

    // Escuta continua da palavra de ativacao (Vosk offline)
    private fun listenWake() {
        if (listening || !isRunning) return
        listening = true
        setStatus("Ouvindo... diga \"Claude\"")
        thread {
            val grammar = "[\"ei claude\", \"claude\", \"cláudio\", \"clóvis\", \"[unk]\"]"
            val rec = Recognizer(model, RATE.toFloat(), grammar)
            val size = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            val buf = ByteArray(size)
            var woke = false
            try {
                mic.startRecording()
                while (listening && isRunning) {
                    val n = mic.read(buf, 0, buf.size)
                    if (n > 0 && rec.acceptWaveForm(buf, n)) {
                        val text = JSONObject(rec.result).optString("text")
                        if (text.contains("claud") || text.contains("cláud")) { woke = true; break }
                    }
                }
            } catch (e: Exception) {
                setStatus("Erro no microfone: ${e.message}")
            } finally {
                try { mic.stop() } catch (_: Exception) {}
                mic.release()
                rec.close()
                listening = false
            }
            if (woke) main.post { onWake() }
        }
    }

    private fun onWake() {
        setStatus("Pode falar...")
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            main.postDelayed({ tg.release() }, 300)
        } catch (_: Exception) {}
        main.postDelayed({ listenCommand() }, 300)
    }

    // Comando: reconhecimento do Google (online, melhor qualidade); se falhar, Vosk
    private fun listenCommand(followUp: Boolean = false) {
        if (followUp) setStatus("Pode continuar...")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { thread { voskCommand() }; return }
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(r: Bundle?) {
                val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                sr.destroy()
                if (t.isNotBlank()) thread { process(t) } else if (followUp) thread { listenWake() } else thread { voskCommand() }
            }
            override fun onError(error: Int) {
                sr.destroy()
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    thread { if (!followUp) say("Não entendi."); listenWake() }
                } else if (followUp) thread { listenWake() } else thread { voskCommand() }
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        })
    }

    private fun voskCommand() {
        val rec = Recognizer(model, RATE.toFloat())
        val size = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        val buf = ShortArray(size / 2)
        val start = System.currentTimeMillis()
        var spoke = false
        var silentSince = 0L
        mic.startRecording()
        while (System.currentTimeMillis() - start < 10_000) {
            val n = mic.read(buf, 0, buf.size)
            if (n <= 0) continue
            var sum = 0.0
            for (k in 0 until n) sum += buf[k].toDouble() * buf[k]
            val loud = Math.sqrt(sum / n) > 600
            val now = System.currentTimeMillis()
            if (loud) { spoke = true; silentSince = 0 }
            else if (spoke) { if (silentSince == 0L) silentSince = now else if (now - silentSince > 1500) break }
            rec.acceptWaveForm(buf, n)
        }
        mic.stop(); mic.release()
        val t = JSONObject(rec.finalResult).optString("text")
        rec.close()
        if (t.isNotBlank()) process(t) else { say("Não entendi."); listenWake() }
    }

    private fun process(text: String) {
        lastCommand = text
        setStatus("Pensando: $text")
        var followUp = false
        try {
            val key = Prefs.getApiKey(this)
            if (key == null) { say("A chave da API não está configurada."); return }
            val reply = AnthropicApi.ask(key, text) { name, inp ->
                when (name) {
                    "play_music" -> if (Actions.play(this, inp.getString("query"), inp.optString("app", "spotify"))) "Tocando." else "Não consegui tocar."
                    "media_control" -> { Actions.media(this, inp.getString("action")); "Feito." }
                    "set_timer" -> if (Actions.timer(this, inp.getInt("seconds"), inp.optString("label", null))) "Timer criado." else "Falhou."
                    "set_alarm" -> if (Actions.alarm(this, inp.getInt("hour"), inp.getInt("minute"), inp.optString("label", null))) "Alarme criado." else "Falhou."
                    "open_app" -> if (Actions.openApp(this, inp.getString("name"))) "Aberto." else "App não encontrado."
                    "list_events" -> Agenda.list(this, inp.getString("start_date"), inp.getInt("days"))
                    "create_event" -> Agenda.create(this, inp.getString("title"), inp.getString("start"),
                        inp.optInt("duration_minutes", 60), inp.optBoolean("all_day", false), inp.optString("calendar", "Tarefas"))
                    else -> "Ferramenta desconhecida."
                }
            }.replace(Regex("[*#_`]"), "").replace(Regex("\\s+"), " ").trim()
            lastReply = reply.ifBlank { "-" }
            if (reply.isNotBlank()) say(reply)
            // Conversa continua: se nao estiver tocando musica, abre o microfone de novo por alguns segundos
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            followUp = !am.isMusicActive
        } catch (e: Exception) {
            lastReply = "Erro: ${e.message}"
            say(if (e.message?.contains("inválida") == true) "A chave da API é inválida." else "Deu erro: " + (e.message ?: "verifique a internet").take(80))
        } finally {
            if (followUp) main.post { listenCommand(followUp = true) } else listenWake()
        }
    }

    // Fala e espera terminar
    private fun say(text: String) {
        if (!ttsReady) return
        val done = CountDownLatch(1)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { done.countDown() }
            @Deprecated("") override fun onError(id: String?) { done.countDown() }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u")
        done.await(15, TimeUnit.SECONDS)
    }
}
