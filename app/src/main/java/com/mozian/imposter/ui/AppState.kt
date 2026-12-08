package com.mozian.imposter.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mozian.imposter.data.Api
import com.mozian.imposter.data.ApiException
import com.mozian.imposter.data.Parse
import com.mozian.imposter.data.PublicRoom
import com.mozian.imposter.data.RoomState
import com.mozian.imposter.data.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

sealed class Screen {
    data object Auth : Screen()
    data object Home : Screen()
    data class Room(val id: String) : Screen()
    data object Settings : Screen()
    data object Reset : Screen()
}

fun arabicError(key: String): String = when (key) {
    "invalid_credentials", "invalid_grant" -> "الإيميل أو الباسورد غلط"
    "user_already_exists", "account_exists" -> "فيه حساب بالإيميل ده بالفعل، اختار دخول"
    "sign_in_needed" -> "الحساب موجود، سجّل دخول"
    "weak_password", "password_too_short" -> "الباسورد ضعيف، خليه ٦ حروف على الأقل"
    "email_address_invalid", "validation_failed" -> "الإيميل أو الرقم مش مظبوط"
    "wrong_password" -> "الباسورد غلط"
    "room_not_found" -> "مفيش روم بالكود ده"
    "room_full" -> "الروم مليانة"
    "room_expired" -> "الروم دي قفلت، اعمل روم جديدة"
    "name_taken" -> "الاسم ده متاخد، اختار اسم تاني"
    "bad_avatar" -> "الصورة مش مظبوطة، جرّب صورة تانية"
    "image_too_big" -> "الصورة كبيرة أوي، اختار صورة أصغر"
    "no_image" -> "مقدرناش نقرا الصورة، جرّب تانية"
    "already_in_game" -> "أنت في جولة شغالة في روم تانية"
    "need_three" -> "محتاجين ٣ لاعبين على الأقل"
    "owner_only" -> "صاحب الروم بس"
    "round_in_progress" -> "فيه جولة شغالة بالفعل"
    "not_your_turn" -> "مش دورك"
    "already_answered" -> "بعت جملتك خلاص، الدور عدّى"
    "empty" -> "اكتب جملة الأول"
    "bad_word" -> "الكلمة فيها لفظ مش مسموح"
    "too_long" -> "الطويل أوي، اختصر"
    "not_in_room" -> "أنت مش في الروم"
    "not_authenticated", "JWT expired", "invalid_token", "PGRST301", "http_401" -> "خلصت الجلسة، سجّل دخول تاني"
    "not_configured" -> "الإعدادات ناقصة"
    "bad_name" -> "الاسم لازم من ٢ لـ ٢٤ حرف"
    else -> "حصلت مشكلة، جرّب تاني"
}

class AppState(val api: Api) {
    var screen by mutableStateOf<Screen>(if (api.signedIn) Screen.Home else Screen.Auth)
    var signedIn by mutableStateOf(api.signedIn)
    var state by mutableStateOf<RoomState?>(null)
    var rooms by mutableStateOf<List<PublicRoom>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var name by mutableStateOf(api.displayName ?: "")
    var avatar by mutableStateOf(api.avatar)
    var gender by mutableStateOf(api.gender)
    var email by mutableStateOf(api.email ?: "")
    var balance by mutableStateOf(100)
    var needsCode by mutableStateOf(false)
    // A taken name stops the player here: nothing else works until it changes.
    var nameBlocked by mutableStateOf(false)
    // The update check, visible to the player: what this build is and what the server has.
    var latestVersion by mutableStateOf(0)
    var latestName by mutableStateOf("")
    var updateChecked by mutableStateOf(false)
    var checkRequested by mutableStateOf(0)

    fun requestUpdateCheck() {
        updateChecked = false
        checkRequested++
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var poll: Job? = null

    fun clearError() { error = null }

    private fun fail(e: Throwable) {
        if (e is ApiException) {
            android.util.Log.e("imposter", "api failed: ${e.code} ${e.key}")
            error = if (arabicError(e.key) == "حصلت مشكلة، جرّب تاني")
                "حصلت مشكلة (${e.code} · ${e.key})" else arabicError(e.key)
        } else {
            android.util.Log.e("imposter", "call failed", e)
            error = "النت مش متاح، جرّب تاني"
        }
    }

    private fun applyProfile(p: JSONObject) {
        balance = p.optInt("balance", balance)
        val n = p.str("display_name")
        if (n.isNullOrBlank()) {
            screen = Screen.Settings
        } else {
            name = n
            avatar = p.str("avatar")
            gender = p.str("gender")
            screen = Screen.Home
        }
    }

    private fun <T> run(block: () -> T, after: (T) -> Unit = {}) {
        busy = true
        scope.launch {
            try {
                val r = block()
                after(r)
            } catch (e: Throwable) { fail(e) } finally { busy = false }
        }
    }

    fun signInEmail(mail: String, password: String) = run({
        api.signIn(mail.trim(), password)
        api.rpc("imp_profile", JSONObject())
    }, {
        signedIn = true
        email = api.email ?: mail
        applyProfile(it)
    })

    /** First-time accounts confirm the address with the code the mail carries. */
    fun confirmSignup(mail: String, code: String, done: () -> Unit = {}) = run({
        api.confirmSignup(mail, code)
        api.rpc("imp_profile", JSONObject())
    }, {
        needsCode = false
        signedIn = true
        email = api.email ?: mail
        applyProfile(it)
        done()
    })

    fun signUpEmail(mail: String, password: String) {
        busy = true
        scope.launch {
            try {
                api.signUp(mail.trim(), password)
                val p = api.rpc("imp_profile", JSONObject())
                signedIn = true
                email = api.email ?: mail
                applyProfile(p)
            } catch (e: Throwable) {
                if (e is com.mozian.imposter.data.ApiException && e.key == "sign_in_needed") {
                    // the server wants the address confirmed first: the mail carries the code
                    needsCode = true
                    error = "بعتنالك كود على إيميلك، اكتبه تحت."
                } else fail(e)
            } finally { busy = false }
        }
    }


    /** Takes the picture off the profile; the name and everything else stay. */
    fun removeAvatar(done: () -> Unit = {}) = run({
        api.rpc("imp_avatar_set", JSONObject().put("p_avatar", JSONObject.NULL))
        api.saveProfile(name, gender, null)
    }, {
        avatar = null
        done()
    })

    /** A taken name stops the player here: nothing else works until it changes. */
    fun saveProfile(newName: String, newGender: String?, newAvatar: String?, done: () -> Unit = {}) {
        busy = true
        scope.launch {
            try {
                api.rpc("imp_profile_upsert", JSONObject()
                    .put("p_name", newName.trim())
                    .put("p_gender", newGender ?: JSONObject.NULL)
                    .put("p_avatar", newAvatar ?: JSONObject.NULL))
                api.saveProfile(newName.trim(), newGender, newAvatar)
                name = newName.trim(); gender = newGender; avatar = newAvatar
                nameBlocked = false
                done()
            } catch (e: Throwable) {
                if (e is com.mozian.imposter.data.ApiException && e.key == "name_taken") {
                    nameBlocked = true
                    error = "الاسم ده متاخد. اختار اسم تاني عشان تكمل."
                } else fail(e)
            } finally { busy = false }
        }
    }

    fun changePassword(newPass: String, done: () -> Unit) = run({
        api.changePassword(newPass)
    }, { done() })

    /** Opens Google in the browser; the answer comes back on imposter://auth/callback. */
    fun startGoogleAuth(ctx: android.content.Context) {
        clearError()
        try {
            // A sheet inside the app, not a trip to the browser: it closes itself when
            // Google sends us back on imposter://auth/callback.
            val tab = androidx.browser.customtabs.CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            tab.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            tab.launchUrl(ctx, android.net.Uri.parse(api.googleAuthUrl()))
        } catch (e: Throwable) {
            try {
                val i = android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(api.googleAuthUrl()))
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            } catch (e2: Throwable) {
                error = "مفيش متصفح على الموبايل يفتح جوجل"
            }
        }
    }

    /** The deep link back from Google: either a session, or a real reason it did not work. */
    fun handleAuthUri(uri: android.net.Uri) {
        clearError()
        val raw = uri.fragment.orEmpty()
        val q = if (raw.isNotBlank()) android.net.Uri.parse("imposter://x?$raw") else uri
        val failure = q.getQueryParameter("error_description") ?: q.getQueryParameter("error")
        if (!failure.isNullOrBlank()) { error = "جوجل ما وافقش على الدخول، جرّب تاني"; return }
        val access = q.getQueryParameter("access_token")
        if (access.isNullOrBlank()) { error = "الدخول بجوجل ما رجعش كامل، جرّب تاني"; return }
        val refresh = q.getQueryParameter("refresh_token")
        run({
            api.adoptSession(access, refresh)
            api.rpc("imp_profile", JSONObject())
        }, {
            signedIn = true
            email = api.email ?: ""
            applyProfile(it)
        })
    }

    /** Sends a six-digit code to a registered address; unknown addresses get the same answer. */
    fun requestReset(mail: String, done: () -> Unit) = run({
        api.recover(mail)
    }, { done() })

    /** Trades the code for a session and sets the new password on it. */
    fun resetPassword(mail: String, code: String, pass: String, done: () -> Unit) = run({
        api.resetWithCode(mail, code, pass)
        api.rpc("imp_profile", JSONObject())
    }, {
        signedIn = true
        email = api.email ?: mail
        applyProfile(it)
        done()
    })

    fun refreshBalance() {
        scope.launch { try { balance = api.rpc("imp_balance", JSONObject()).optInt("balance", balance) } catch (_: Throwable) {} }
    }

    fun uploadAvatar(uri: android.net.Uri, done: (String) -> Unit = {}) = run({
        api.uploadAvatar(uri)
    }, { url ->
        // the photo is saved on its own, so a blank name can never block it
        api.rpc("imp_avatar_set", JSONObject().put("p_avatar", url))
        api.saveProfile(name, gender, url)
        avatar = url
        done(url)
    })

    fun signOut() {
        stopPolling()
        api.signOut()
        signedIn = false; state = null; rooms = emptyList(); screen = Screen.Auth
    }

    fun refreshRooms() = run({
        Parse.publicRooms(api.rpcArray("imp_public_rooms", JSONObject()))
    }, { rooms = it })

    fun createRoom(roomName: String, mode: String, seconds: Int, password: String?, isPublic: Boolean, maxPlayers: Int = 12) = run({
        api.rpc("imp_create_room", JSONObject()
            .put("p_name", roomName.ifBlank { "روم" })
            .put("p_mode", mode)
            .put("p_round_seconds", seconds)
            .put("p_password", password ?: JSONObject.NULL)
            .put("p_is_public", isPublic)
            .put("p_max_players", maxPlayers))
    }, {
        val id = it.optString("room_id")
        api.saveRoom(id)
        enter(id)
    })

    fun joinRoom(code: String, password: String?) = run({
        api.rpc("imp_join_room", JSONObject()
            .put("p_code", code.trim().uppercase())
            .put("p_password", password ?: JSONObject.NULL))
    }, {
        val id = it.optString("room_id")
        api.saveRoom(id)
        enter(id)
    })

    fun enter(roomId: String) {
        screen = Screen.Room(roomId)
        startPolling(roomId)
    }

    fun leaveRoom() {
        val id = (screen as? Screen.Room)?.id ?: return
        stopPolling()
        scope.launch { try { api.rpc("imp_leave_room", JSONObject().put("p_room", id)) } catch (_: Throwable) {} }
        api.saveRoom(null)
        state = null
        screen = Screen.Home
    }

    fun startPolling(roomId: String) {
        if (poll?.isActive == true) return
        poll = scope.launch {
            while (true) {
                try {
                    val o = api.rpc("imp_sync", JSONObject().put("p_room", roomId))
                    val s = Parse.state(o)
                    api.syncClockMs(o.optLong("server_now_ms", 0L))
                    state = s
                } catch (e: Throwable) {
                    if (e is ApiException && e.key == "not_authenticated") {
                        api.saveRoom(null); state = null; signedIn = false; screen = Screen.Auth
                        break
                    }
                    if (e is ApiException && e.key == "not_in_room") {
                        api.saveRoom(null); state = null; screen = Screen.Home
                        break
                    }
                }
                delay(1000)
            }
        }
    }

    fun stopPolling() { poll?.cancel(); poll = null }

    private fun act(fn: (String) -> JSONObject) {
        val id = (screen as? Screen.Room)?.id ?: return
        scope.launch {
            try { fn(id) } catch (e: Throwable) { fail(e) }
        }
    }

    fun cancelRoom() = act { api.rpc("imp_cancel_room", JSONObject().put("p_room", it)) }
    fun startRound() = act { api.rpc("imp_start_round", JSONObject().put("p_room", it)) }
    fun requestEarly() = act { api.rpc("imp_request_early", JSONObject().put("p_room", it)) }
    fun submitAnswer(text: String) = act { api.rpc("imp_submit_answer", JSONObject().put("p_room", it).put("p_text", text)) }
    fun vote(target: String) = act { api.rpc("imp_cast_vote", JSONObject().put("p_room", it).put("p_target", target)) }
    fun guess(text: String) = act { api.rpc("imp_submit_guess", JSONObject().put("p_room", it).put("p_text", text)) }
    fun sendPhrase(phraseId: Long) = act { api.rpc("imp_send_phrase", JSONObject().put("p_room", it).put("p_phrase_id", phraseId)) }
}
