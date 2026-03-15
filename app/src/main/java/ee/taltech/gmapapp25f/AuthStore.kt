package ee.taltech.gmapapp25f

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class AuthStore(context: Context) {
    private val appContext = context.applicationContext
    private val masterKey = MasterKey.Builder(appContext)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()
    private val prefs = createEncryptedPrefs()

    private fun createEncryptedPrefs() = try {
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (ex: Exception) {
        // If the keyset is corrupted or invalid, wipe and recreate to recover.
        appContext.deleteSharedPreferences(PREFS_NAME)
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun setToken(token: String) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putBoolean(KEY_GUEST_MODE, false)
            .apply()
    }

    fun getToken(): String? {
        return prefs.getString(KEY_TOKEN, null)
    }

    fun setGuestMode(enabled: Boolean) {
        val editor = prefs.edit().putBoolean(KEY_GUEST_MODE, enabled)
        if (enabled) {
            editor.remove(KEY_TOKEN)
        }
        editor.apply()
    }

    fun isGuestMode(): Boolean {
        return prefs.getBoolean(KEY_GUEST_MODE, false)
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_GUEST_MODE)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "secure_auth"
        private const val KEY_TOKEN = "jwt_token"
        private const val KEY_GUEST_MODE = "guest_mode"
    }
}
