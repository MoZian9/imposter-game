package com.mozian.imposter.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Opening the app with a fingerprint instead of a password.
 *
 * The refresh token is never kept in the clear: it is encrypted with a key that lives inside the
 * Android Keystore and never leaves it, so a copy of the preferences is worth nothing on another
 * phone. On this phone the app asks for the fingerprint or face before it uses the token.
 */
object Biometric {
    private const val ALIAS = "imposter_biometric_v2"
    private const val PREFS = "imposter_bio"
    private const val KEY_TOKEN = "token"
    private const val KEY_IV = "iv"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * True when this phone has a fingerprint or face the system trusts at all. Never throws: a
     * phone whose biometric service answers badly should lose the switch, not crash the page.
     */
    fun supported(ctx: Context): Boolean = runCatching {
        BiometricManager.from(ctx)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    /** True when the phone has a biometric the system trusts and we hold something to unlock. */
    fun usable(ctx: Context): Boolean = runCatching {
        BiometricManager.from(ctx)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS && prefs(ctx).getString(KEY_TOKEN, null) != null
    }.getOrDefault(false)

    fun forget(ctx: Context) {
        prefs(ctx).edit().remove(KEY_TOKEN).remove(KEY_IV).apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // The key itself does not demand a fresh fingerprint: a key that does cannot be
                // used to encrypt at save time without a prompt in the middle of a sign-in, and
                // that is exactly why nothing was ever stored. The fingerprint gate is the
                // BiometricPrompt the app shows before it decrypts, and the key still never
                // leaves the Keystore, so the stored bytes are useless on another phone.
                .setUserAuthenticationRequired(false)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
        )
        return gen.generateKey()
    }

    /**
     * Encrypts and keeps the token. Called right after a real sign-in, so the next visit can be
     * opened with a fingerprint. A phone without an enrolled biometric simply never gets here.
     */
    fun remember(ctx: Context, refreshToken: String?) {
        if (refreshToken.isNullOrBlank()) return
        if (BiometricManager.from(ctx)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) return
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val bytes = cipher.doFinal(refreshToken.toByteArray())
            prefs(ctx).edit()
                .putString(KEY_TOKEN, Base64.encodeToString(bytes, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
        }
    }

    /**
     * Asks for the fingerprint, then hands back the token it unlocks. A refusal, a wrong finger or
     * a cancelled prompt calls back with null and nothing is changed.
     */
    fun prompt(activity: FragmentActivity, onToken: (String?) -> Unit) {
        val ctx = activity.applicationContext
        val saved = prefs(ctx).getString(KEY_TOKEN, null)
        val iv = prefs(ctx).getString(KEY_IV, null)
        if (saved == null || iv == null) { onToken(null); return }
        val cipher = runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            }
        }.getOrNull()
        if (cipher == null) { onToken(null); return }

        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val c = result.cryptoObject?.cipher ?: cipher
                    val token = runCatching {
                        String(c.doFinal(Base64.decode(saved, Base64.NO_WRAP)))
                    }.getOrNull()
                    onToken(token)
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onToken(null)
                }
                override fun onAuthenticationFailed() {
                    // one wrong finger is not a failure of the whole attempt: the prompt stays up
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("الدخول بالبصمة")
            .setSubtitle("حط صباعك عشان تدخل على حسابك")
            .setNegativeButtonText("استخدم الباسورد")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}
