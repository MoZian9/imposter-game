package com.mozian.imposter.data

import android.content.Context
import com.mozian.imposter.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, val key: String) : Exception(key)

class Api(private val ctx: Context) {
    private val json = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
    private val prefs = ctx.getSharedPreferences("imposter", Context.MODE_PRIVATE)

    var token: String? = prefs.getString("token", null); private set
    var refreshToken: String? = prefs.getString("rtoken", null); private set
    var sessionLost: Boolean = false; private set
    var userId: String? = prefs.getString("uid", null); private set
    var email: String? = prefs.getString("email", null); private set
    // The cached name is kept with the account that wrote it: a phone that has held two accounts
    // must never show the other one's name while the session is still being read.
    private var nameOwner: String? = prefs.getString("name_uid", null)
    var displayName: String? = prefs.getString("name", null)
        .takeIf { nameOwner != null && nameOwner == prefs.getString("uid", null) }
        private set
    var avatar: String? = prefs.getString("avatar", null); private set
    var gender: String? = prefs.getString("gender", null); private set
    var lastRoom: String? = prefs.getString("room", null); private set
    var clockSkewMs: Long = prefs.getLong("skew", 0L); private set
    // The in-room sounds, on until he turns them off in the room's settings.
    var soundsOn: Boolean = prefs.getBoolean("sounds", true); private set

    private val base = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anon = BuildConfig.SUPABASE_ANON_KEY

    val configured: Boolean get() = base.isNotBlank() && anon.isNotBlank()
    val signedIn: Boolean get() = !token.isNullOrBlank()


    /** The session's refresh token, for the fingerprint lock. Never shown, never logged. */
    val savedRefreshToken: String? get() = refreshToken

    /** The last address that signed in. Kept across sign-out on purpose: the field is ready next time. */
    var lastEmail: String? = prefs.getString("last_email", null); private set

    private fun save(tok: String?, uid: String?, mail: String?, rt: String? = refreshToken) {
        token = tok; userId = uid; email = mail; refreshToken = rt
        prefs.edit().putString("token", tok).putString("uid", uid).putString("email", mail)
            .putString("rtoken", rt).apply()
        if (!mail.isNullOrBlank()) {
            lastEmail = mail
            prefs.edit().putString("last_email", mail).apply()
        }
    }

    /** Exchanges the stored refresh token for a fresh access token. Returns true on success. */
    private fun refreshSession(): Boolean {
        val rt = refreshToken ?: return false
        return try {
            val o = post("/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", rt))
            val t = o.optString("access_token")
            if (t.isBlank()) false
            else {
                save(t, o.optJSONObject("user")?.optString("id") ?: userId, email,
                    o.optString("refresh_token").ifBlank { rt })
                true
            }
        } catch (e: Exception) { false }
    }

    private fun dropSession() {
        sessionLost = true
        save(null, null, null, null)
    }

    private fun exec(req: Request): JSONObject {
        var call = req
        var res = client.newCall(call).execute()
        if (res.code == 401 && refreshToken != null && !call.url.encodedQuery.orEmpty().contains("refresh_token")) {
            res.close()
            if (refreshSession()) {
                call = call.newBuilder().header("Authorization", "Bearer $token").build()
                res = client.newCall(call).execute()
            } else {
                dropSession()
            }
        }
        res.use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val key = try {
                    JSONObject(body).optString("error_code").ifBlank { JSONObject(body).optString("message") }
                } catch (e: Exception) { "" }
                throw ApiException(res.code, key.ifBlank { "http_${res.code}" })
            }
            return if (body.isBlank()) JSONObject() else JSONObject(body)
        }
    }

    private fun post(path: String, payload: JSONObject, auth: Boolean = false): JSONObject {
        val b = Request.Builder().url("$base$path")
            .header("apikey", anon)
            .header("Content-Type", "application/json")
        if (auth && token != null) b.header("Authorization", "Bearer $token")
        return exec(b.post(payload.toString().toRequestBody(json)).build())
    }

    private fun put(path: String, payload: JSONObject): JSONObject {
        val b = Request.Builder().url("$base$path")
            .header("apikey", anon)
            .header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return exec(b.put(payload.toString().toRequestBody(json)).build())
    }

    private fun authSession(o: JSONObject) {
        val tok = o.optString("access_token")
        if (tok.isBlank()) throw ApiException(401, "no_session")
        val user = o.optJSONObject("user")
        save(tok, user?.optString("id"), user?.optString("email"), o.optString("refresh_token"))
    }

    /** Sign-in only. A wrong password is an error; it never creates an account. */
    fun signIn(mail: String, password: String) {
        try {
            authSession(post("/auth/v1/token?grant_type=password",
                JSONObject().put("email", mail).put("password", password)))
        } catch (e: ApiException) {
            throw when {
                e.code == 400 || e.key == "invalid_grant" || e.key == "invalid_credentials" ->
                    ApiException(400, "wrong_password")
                else -> e
            }
        }
    }

    /** Signs in with the refresh token a fingerprint unlocked. Same session as any other sign-in. */
    fun signInWithRefresh(rt: String) {
        try {
            authSession(post("/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", rt)))
        } catch (e: ApiException) {
            throw when {
                e.code == 400 || e.key == "invalid_grant" -> ApiException(400, "session_expired")
                else -> e
            }
        }
    }

    /** Sign-up only. An existing account is refused and says so; it never signs the person in. */
    fun signUp(mail: String, password: String) {
        val r = try {
            post("/auth/v1/signup", JSONObject().put("email", mail).put("password", password))
        } catch (e: ApiException) {
            throw when {
                e.key == "user_already_exists" || e.key == "email_exists" || e.code == 422 ->
                    ApiException(409, "account_exists")
                else -> e
            }
        }
        if (r.optString("access_token").isBlank()) {
            // no session handed back: the account exists but is not signed in, so sign in properly
            throw ApiException(401, "sign_in_needed")
        }
        authSession(r)
    }

    /** Confirms a brand-new address with the code the mail carried. */
    fun confirmSignup(mail: String, code: String) {
        authSession(post("/auth/v1/verify", JSONObject()
            .put("type", "signup").put("email", mail.trim()).put("token", code.trim())))
    }

    /** Sends a six-digit recovery code to a registered address. */
    fun recover(mail: String) {
        post("/auth/v1/recover", JSONObject().put("email", mail.trim()))
    }

    /** Verifies the code, takes the session it hands back, then sets the new password. */
    fun resetWithCode(mail: String, code: String, newPassword: String) {
        val r = post("/auth/v1/verify", JSONObject()
            .put("type", "recovery").put("email", mail.trim()).put("token", code.trim()))
        authSession(r)
        changePassword(newPassword)
    }

    fun changePassword(newPassword: String) {
        put("/auth/v1/user", JSONObject().put("password", newPassword))
    }

    /** The sign-in methods this account already carries: "email" (a password) and/or "google". */
    fun identities(): List<String> {
        val tok = token ?: throw ApiException(401, "not_authenticated")
        val b = Request.Builder().url("$base/auth/v1/user")
            .header("apikey", anon).header("Authorization", "Bearer $tok")
        val o = exec(b.get().build())
        val out = ArrayList<String>()
        val a = o.optJSONArray("identities") ?: return out
        for (i in 0 until a.length()) {
            val p = a.optJSONObject(i)?.optString("provider").orEmpty()
            if (p.isNotEmpty()) out.add(p)
        }
        return out
    }

    /**
     * The Google round trip that attaches Google to the account already signed in, instead of
     * signing in with it. The callback lands on the same imposter://auth/callback, carrying the
     * same account, so the app only has to look at its methods again afterwards.
     */
    fun linkGoogleUrl(): String {
        val tok = token ?: throw ApiException(401, "not_authenticated")
        val b = Request.Builder()
            .url("$base/auth/v1/user/identities/authorize?provider=google&skip_http_redirect=true")
            .header("apikey", anon).header("Authorization", "Bearer $tok")
            .header("Content-Type", "application/json")
        val o = exec(b.post("{}".toRequestBody(json)).build())
        val url = o.optString("url")
        if (url.isBlank()) throw ApiException(400, "link_unavailable")
        return url
    }

    /** The browser round trip to Google, landing back on this app's own scheme. */
    fun googleAuthUrl(): String =
        "$base/auth/v1/authorize?provider=google&redirect_to=" +
            java.net.URLEncoder.encode("imposter://auth/callback", "UTF-8")

    /** Takes the session the deep link carried and stores it exactly like a password sign-in. */
    fun adoptSession(access: String, refresh: String?) {
        var sub: String? = null
        var mail: String? = null
        try {
            val body = String(android.util.Base64.decode(access.split(".")[1], android.util.Base64.URL_SAFE))
            val o = JSONObject(body)
            sub = o.optString("sub").ifBlank { null }
            mail = o.optString("email").ifBlank { null }
        } catch (e: Exception) { }
        save(access, sub, mail, refresh)
    }

    /**
     * The account is gone for good, so nothing on this phone may still open it: the fingerprint
     * copy is dropped and the switch goes back to off. Signing out is different and keeps it - that
     * is the whole point of the fingerprint.
     */
    /** A deleted account takes its gender with it: the next sign-in screen starts from masculine. */
    fun forgetDeviceGender() {
        prefs.edit().remove("gender").apply()
        gender = null
    }

    fun forgetBiometric() {
        runCatching { Biometric.setEnabled(ctx, false) }
    }

    fun signOut() {
        sessionLost = false
        save(null, null, null, null)
        // The gender stays on the phone on purpose: he picked it when he made the account, and the
        // sign-in screen has to keep speaking to him the same way after a sign-out.
        prefs.edit().remove("name").remove("avatar").remove("room").apply()
        displayName = null; avatar = null; lastRoom = null
    }

    fun saveProfile(name: String, gender: String?, avatar: String?) {
        displayName = name; this.gender = gender; this.avatar = avatar
        nameOwner = userId
        prefs.edit().putString("name", name).putString("gender", gender).putString("avatar", avatar)
            .putString("name_uid", userId).apply()
    }

    /**
     * The version whose update reward was already announced on this phone for this account, 0 when
     * none was. The key carries the account id, so two accounts on one phone do not silence each
     * other. It is a local note, not a server record: clearing the app data forgets it.
     */
    fun rewardShownVersion(): Int = prefs.getInt("reward_shown_v_" + (userId ?: "none"), 0)
    fun markRewardShown(version: Int) {
        prefs.edit().putInt("reward_shown_v_" + (userId ?: "none"), version).apply()
    }

    /** When the app last went to the background. 0 means it never did since the last sign-in. */
    fun markBackground(at: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("bg_at", at).apply()
    }

    fun backgroundStopAt(): Long = prefs.getLong("bg_at", 0L)

    fun clearBackground() { prefs.edit().remove("bg_at").apply() }

    /** The last category list the server sent, kept so the game opens offline with the same chips. */
    fun cachedCategories(): List<String> =
        runCatching {
            val raw = prefs.getString("cats", null) ?: return emptyList()
            val a = org.json.JSONArray(raw)
            (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())

    fun saveCategories(list: List<String>) {
        prefs.edit().putString("cats", org.json.JSONArray(list).toString()).apply()
    }

    fun saveSounds(on: Boolean) {
        soundsOn = on
        prefs.edit().putBoolean("sounds", on).apply()
    }

    fun saveRoom(roomId: String?) {
        lastRoom = roomId
        prefs.edit().putString("room", roomId).apply()
    }

    /** Uploads the picked photo into this user's own folder and returns its public URL. */
    fun uploadAvatar(uri: android.net.Uri): String {
        if (!configured) throw ApiException(0, "not_configured")
        val tok = token ?: throw ApiException(401, "not_authenticated")
        val uid = userId ?: throw ApiException(401, "not_authenticated")
        val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
        val ext = if (mime.contains("png")) "png" else "jpg"
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw ApiException(0, "no_image")
        if (bytes.size > 4_000_000) throw ApiException(0, "image_too_big")
        val path = "$uid/avatar.$ext"
        val req = Request.Builder().url("$base/storage/v1/object/avatars/$path")
            .header("apikey", anon)
            .header("Authorization", "Bearer $tok")
            .header("x-upsert", "true")
            .post(bytes.toRequestBody(mime.toMediaType())).build()
        exec(req)
        return "$base/storage/v1/object/public/avatars/$path"
    }

    fun rpc(name: String, payload: JSONObject): JSONObject {
        if (!configured) throw ApiException(0, "not_configured")
        if (token == null) throw ApiException(401, "not_authenticated")
        return post("/rest/v1/rpc/$name", payload, auth = true)
    }

    /** A server-side function, called with the player's own token. */
    fun function(name: String, payload: JSONObject): JSONObject {
        if (!configured) throw ApiException(0, "not_configured")
        if (token == null) throw ApiException(401, "not_authenticated")
        return post("/functions/v1/$name", payload, auth = true)
    }

    /** For RPCs that return a jsonb array (PostgREST sends the bare array). */
    fun rpcArray(name: String, payload: JSONObject): org.json.JSONArray {
        if (!configured) throw ApiException(0, "not_configured")
        if (token == null) throw ApiException(401, "not_authenticated")
        val req = Request.Builder().url("$base/rest/v1/rpc/$name")
            .header("apikey", anon)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(json)).build()
        var call = req
        var res = client.newCall(call).execute()
        if (res.code == 401 && refreshToken != null) {
            res.close()
            if (refreshSession()) { call = call.newBuilder().header("Authorization", "Bearer $token").build(); res = client.newCall(call).execute() }
            else dropSession()
        }
        res.use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val key = try { JSONObject(body).optString("message") } catch (e: Exception) { "" }
                throw ApiException(res.code, key.ifBlank { "http_${res.code}" })
            }
            return if (body.isBlank()) org.json.JSONArray() else org.json.JSONArray(body)
        }
    }

    fun syncClockMs(serverMs: Long) {
        if (serverMs <= 0L) return
        clockSkewMs = serverMs - System.currentTimeMillis()
        prefs.edit().putLong("skew", clockSkewMs).apply()
    }

    fun syncClock(serverNowIso: String) {
        val server = parseIso(serverNowIso) ?: return
        clockSkewMs = server - System.currentTimeMillis()
        prefs.edit().putLong("skew", clockSkewMs).apply()
    }

    fun now(): Long = System.currentTimeMillis() + clockSkewMs

    private fun parseIso(s: String): Long? = try {
        val cleaned = s.replace(Regex("\\.\\d+"), "")
        java.time.Instant.parse(if (cleaned.endsWith("Z")) cleaned else cleaned + "Z").toEpochMilli()
    } catch (e: Exception) { null }
}
