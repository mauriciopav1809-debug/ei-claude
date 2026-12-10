package com.eiclaude

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object Prefs {
    private fun prefs(c: Context) = EncryptedSharedPreferences.create(
        c, "eiclaude_prefs",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun getApiKey(c: Context): String? = prefs(c).getString("api", null)
    fun setApiKey(c: Context, k: String) = prefs(c).edit().putString("api", k).apply()
}
