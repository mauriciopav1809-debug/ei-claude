package com.eiclaude

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.eiclaude.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    private val refresh = object : Runnable {
        override fun run() {
            b.tvStatus.text = "Versão ${BuildConfig.VERSION_NAME}\nStatus: ${ClaudeService.status}"
            b.tvLast.text = "Último: ${ClaudeService.lastCommand}\nResposta: ${ClaudeService.lastReply}"
            b.btnToggle.text = if (ClaudeService.isRunning) "Parar" else "Iniciar"
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        if (Prefs.getApiKey(this) != null) b.etApiKey.hint = "Chave já salva (cole outra para trocar)"

        b.btnSaveKey.setOnClickListener {
            val k = b.etApiKey.text.toString().trim()
            if (k.startsWith("sk-ant-")) {
                Prefs.setApiKey(this, k); b.etApiKey.setText("")
                Toast.makeText(this, "Chave salva", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "Chave inválida", Toast.LENGTH_SHORT).show()
        }
        b.btnBattery.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        b.btnOverlay.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        b.btnToggle.setOnClickListener {
            val i = Intent(this, ClaudeService::class.java)
            if (ClaudeService.isRunning) stopService(i)
            else if (hasMic()) ContextCompat.startForegroundService(this, i)
            else askPerms()
        }
        askPerms()
    }

    override fun onResume() { super.onResume(); handler.post(refresh) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(refresh) }

    private fun hasMic() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askPerms() {
        val p = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        val need = p.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) perms.launch(need.toTypedArray())
    }
}
