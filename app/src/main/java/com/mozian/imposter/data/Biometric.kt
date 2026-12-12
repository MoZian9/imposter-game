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
 * phone. The fingerprint is the gate the app shows before it uses that token.
 *
 * The key deliberately does NOT require user authentication, and the prompt carries no
 * CryptoObject. A key that requires authentication cannot be used to encrypt at save time (there
 * is no prompt in the middle of a sign-in), and handing the prompt a CryptoObject built from a key
 * that does not require authentication is not the documented pattern - that mix is what closed the
 * app on the phone. Encryption at rest comes from the Keystore key; the fingerprint is the door.
 */
/**
 * The decisions of the fingerprint door, with no Android in the way, so the whole table can be
 * tested on the JVM: which conditions put the button on the sign-in screen, and whether a token is
 * allowed to be stored at all.
 */
object BiometricRules {
    /**
     * The button exists only when all three hold: the player turned it on inside the settings, this
     * phone has a fingerprint the system trusts, and a session is actually stored to unlock.
     */
    fun canOffer(enabled: Boolean, supported: Boolean, hasSession: Boolean): Boolean =
        enabled && supported && hasSession

    /**
     * A token is stored only when the player turned the switch on and there is a real token. A
     * switch that is off never writes anything, which is what keeps it off across restarts.
     */
    fun shouldStore(enabled: Boolean, token: String?): Boolean =
        enabled && !token.isNullOrBlank()

    /** Turning the switch on only sticks when a session is there to unlock; otherwise it falls back. */
    fun switchStaysOn(requestedOn: Boolean, offeredNow: Boolean): Boolean =
        requestedOn && offeredNow
}

object Biometric {
    private const val ALIAS = "imposter_biometric_v2"
    private const val PREFS = "imposter_bio"
    private const val KEY_TOKEN = "token"
    private const val KEY_IV = "iv"
    private const val KEY_ENABLED = "enabled"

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

    /**
     * The player's own choice, kept on the phone. Off unless he turned it on in the settings, and
     * it survives a restart: turning the switch off has to stay off, not come back on its own the
     * next time the app opens.
     */
    fun enabled(ctx: Context): Boolean = runCatching {
        prefs(ctx).getBoolean(KEY_ENABLED, false)
    }.getOrDefault(false)

    /** The switch. Turning it off throws the stored token away in the same breath. */
    fun setEnabled(ctx: Context, on: Boolean) {
        runCatching { prefs(ctx).edit().putBoolean(KEY_ENABLED, on).apply() }
        if (!on) forget(ctx)
    }

    /**
     * True only when all three hold: the player turned it on, this phone has a fingerprint the
     * system trusts, and a session is actually stored to unlock. Anything less and the sign-in
     * screen shows no fingerprint button at all.
     */
    fun usable(ctx: Context): Boolean = runCatching {
        BiometricRules.canOffer(
            enabled = enabled(ctx),
            supported = supported(ctx),
            hasSession = prefs(ctx).getString(KEY_TOKEN, null) != null
        )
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
        // nothing is stored while the switch is off, and nothing is stored when there is no token
        val token = refreshToken
        if (!BiometricRules.shouldStore(enabled(ctx), token)) return
        val real = token ?: return
        if (BiometricManager.from(ctx)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) return
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val bytes = cipher.doFinal(real.toByteArray())
            prefs(ctx).edit()
                .putString(KEY_TOKEN, Base64.encodeToString(bytes, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .apply()
        }
    }

    /**
     * Asks for the fingerprint, then hands back the token behind it. A refusal, a wrong finger or a
     * cancelled prompt calls back with null and nothing is changed.
     *
     * No CryptoObject: the prompt is the door, the Keystore key is the lock on the stored token.
     * Anything the prompt throws is caught here, so a phone that misbehaves leaves the button doing
     * nothing instead of closing the app - and the exception is written to the log so the next
     * report can name it instead of guessing.
     */
    fun prompt(activity: FragmentActivity, onToken: (String?) -> Unit) {
        val ctx = activity.applicationContext
        val saved = prefs(ctx).getString(KEY_TOKEN, null)
        val iv = prefs(ctx).getString(KEY_IV, null)
        if (saved == null || iv == null) { onToken(null); return }
        if (!enabled(ctx) || !supported(ctx)) { onToken(null); return }

        try {
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onToken(decrypt(ctx, saved, iv))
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
            prompt.authenticate(info)
        } catch (t: Throwable) {
            android.util.Log.e("ImposterBio", "the fingerprint prompt could not open", t)
            onToken(null)
        }
    }

    /** Decrypts the stored token with the Keystore key. Null on any failure: never a crash. */
    private fun decrypt(ctx: Context, saved: String, iv: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, key(),
            GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
        )
        String(cipher.doFinal(Base64.decode(saved, Base64.NO_WRAP)))
    }.onFailure { android.util.Log.e("ImposterBio", "the saved session could not be unlocked", it) }
        .getOrNull()
}
