package com.mozian.imposter.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mozian.imposter.data.Announcement
import com.mozian.imposter.data.Api
import com.mozian.imposter.data.Sounds
import com.mozian.imposter.data.ApiException
import com.mozian.imposter.data.Friend
import com.mozian.imposter.data.FriendsData
import com.mozian.imposter.data.MyRoom
import com.mozian.imposter.data.Invite
import com.mozian.imposter.data.PlayerHit
import com.mozian.imposter.data.Parse
import com.mozian.imposter.data.PublicRoom
import com.mozian.imposter.data.RoomState
import com.mozian.imposter.data.Session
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
    data object Friends : Screen()
    data object Profile : Screen()
    data object Rooms : Screen()
}

fun arabicError(key: String): String = when (key) {
    "invalid_credentials", "invalid_grant" -> "الإيميل أو الباسورد غلط"
    "user_already_exists", "account_exists" -> Say.g("فيه حساب بالإيميل ده بالفعل، اختار دخول", "فيه حساب بالإيميل ده بالفعل، اختاري دخول")
    "sign_in_needed" -> Say.g("الحساب موجود، سجّل دخول", "الحساب موجود، سجّلي دخول")
    "weak_password", "password_too_short" -> "الباسورد ضعيف، خليه ٦ حروف على الأقل"
    "email_address_invalid", "validation_failed" -> "الإيميل أو الرقم مش مظبوط"
    "wrong_password" -> "الباسورد غلط"
    "current_password_wrong" -> "الباسورد الحالي مش صح"
    "wait_five" -> Say.g("استنى ٥ دقايق وجرب تاني", "استني ٥ دقايق وجربي تاني")
    "room_not_found" -> "مفيش روم بالكود ده"
    "room_full" -> "الروم مليانة"
    "room_expired" -> Say.g("الروم دي قفلت، اعمل روم جديدة", "الروم دي قفلت، اعملي روم جديدة")
    "name_taken" -> Say.g("الاسم ده متاخد، اختار اسم تاني", "الاسم ده متاخد، اختاري اسم تاني")
    "name_similar" -> Say.g("الاسم ده قريب أوي من اسم موجود في اللعبة، اختار اسم مختلف", "الاسم ده قريب أوي من اسم موجود في اللعبة، اختاري اسم مختلف")
    "bad_avatar" -> Say.g("الصورة مش مظبوطة، جرّب صورة تانية", "الصورة مش مظبوطة، جرّبي صورة تانية")
    "image_too_big" -> Say.g("الصورة كبيرة أوي، اختار صورة أصغر", "الصورة كبيرة أوي، اختاري صورة أصغر")
    "no_image" -> Say.g("مقدرناش نقرا الصورة، جرّب تانية", "مقدرناش نقرا الصورة، جرّبي تانية")
    "already_in_game" -> Say.g("أنت في جولة شغالة في روم تانية", "إنتي في جولة شغالة في روم تانية")
    "need_three" -> "محتاجين ٣ لاعبين على الأقل"
    "owner_only" -> "صاحب الروم بس"
    "round_in_progress" -> "فيه جولة شغالة بالفعل"
    "not_your_turn" -> "مش دورك"
    "already_sent_this_turn" ->
        Say.g("بعت في دورك خلاص، الشات اتقفل لحد دورك الجاي", "بعتّي في دورك خلاص، الشات اتقفل لحد دورك الجاي")
    "already_answered" -> Say.g("بعت جملتك خلاص، الدور عدّى", "بعتّي جملتك خلاص، الدور عدّى")
    "empty" -> Say.g("اكتب جملة الأول", "اكتبي جملة الأول")
    "bad_word" -> "الكلمة فيها لفظ مش مسموح"
    "too_long" -> Say.g("الطويل أوي، اختصر", "الطويل أوي، اختصري")
    "not_in_room" -> Say.g("أنت مش في الروم", "إنتي مش في الروم")
    "not_authenticated", "JWT expired", "invalid_token", "PGRST301", "http_401" ->
        Say.g("خلصت الجلسة، سجّل دخول تاني", "خلصت الجلسة، سجّلي دخول تاني")
    "not_configured" -> "الإعدادات ناقصة"
    "bad_name" -> "الاسم لازم من ٢ لـ ٢٤ حرف"
    "blocked_pair" -> "مش ممكن تبقوا في روم واحدة"
    "no_such_player" -> "مفيش لاعب باليوزر ده"
    "self_friend" -> Say.g("ده اليوزر بتاعك", "اليوزر بتاعك")
    "not_friend" -> "ده مش من أصدقائك"
    "not_enough_coins" -> "الـ \u2066Coin\u2069 مش كفاية"
    "nothing_to_send" -> "مفيش حد ينفع تبعتله دلوقتي"
    "wait" -> "صاحبك ده استلم الكوينز النهاردة"
    "over_email_send_rate_limit" -> Say.g("لازم تستنى دقيقة بين كل كود والتاني، جرّب بعد شوية", "لازم تستني دقيقة بين كل كود والتاني، جرّبي بعد شوية")
    "over_request_rate_limit", "rate_limit_exceeded" -> Say.g("طلبات كتير في وقت قصير، استنى شوية", "طلبات كتير في وقت قصير، استني شوية")
    "email_not_confirmed" -> Say.g("الإيميل مش متأكد، اكتب الكود اللي وصلك", "الإيميل مش متأكد، اكتبي الكود اللي وصلك")
    "otp_expired" -> "الكود خلص وقته، اطلب كود جديد"
    "email_provider_disabled" -> "الإيميل مش متاح دلوقتي"
    else -> GENERIC_ERROR
}

/** The one sentence a failed call shows when its cause has no plainer wording. */
val GENERIC_ERROR: String get() = Say.g("حصلت مشكلة، جرّب تاني", "حصلت مشكلة، جرّبي تاني")

/**
 * Numbers inside an Arabic sentence, in Arabic-Indic digits. Latin digits and Latin words inside
 * Arabic are what turned the daily line into "١٢ بالليل بتوقيت النهاردة. الباقي بعد Coin حدت 100".
 */
fun arabicNum(n: Int): String {
    val digits = "٠١٢٣٤٥٦٧٨٩"
    return n.toString().map { if (it in '0'..'9') digits[it - '0'] else it }.joinToString("")
}

/**
 * An Arabic count the way it is said: one takes the singular («دقيقة واحدة»), two takes the dual
 * («دقيقتين»), three to ten take the plural («٥ دقائق»), and eleven and up go back to the singular
 * («١٥ دقيقة»). The number is written only from three up, because «دقيقة واحدة» is said without one.
 */
fun countText(n: Int, one: String, two: String, few: String, many: String): String = when {
    n == 1 -> one
    n == 2 -> two
    n in 3..10 -> "${arabicNum(n)} $few"
    else -> "${arabicNum(n)} $many"
}

/** A length of time: ٥ دقائق and ١٠ دقائق, but ١٥ دقيقة, and دقيقة واحدة for one. */
fun minutesText(minutes: Int): String =
    countText(minutes, "دقيقة واحدة", "دقيقتين", "دقائق", "دقيقة")

fun secondsText(seconds: Int): String =
    countText(seconds, "ثانية واحدة", "ثانيتين", "ثواني", "ثانية")

fun messagesText(count: Int): String =
    countText(count, "رسالة واحدة", "رسالتين", "رسائل", "رسالة")

fun categoriesText(count: Int): String =
    countText(count, "فئة واحدة", "فئتين", "فئات", "فئة")

/** The bare noun for a number of players, for lines that already write the number themselves. */
fun playersNoun(count: Int): String = when {
    count == 2 || count in 3..10 -> Say.g("لاعبين", "لاعبات")
    else -> Say.g("لاعب", "لاعبة")
}

/** Players are people, so the noun follows the player's own gender. */
fun playersText(count: Int): String = when {
    count == 1 -> Say.g("لاعب واحد", "لاعبة واحدة")
    count == 2 -> Say.g("لاعبين", "لاعبتين")
    count in 3..10 -> "${arabicNum(count)} ${Say.g("لاعبين", "لاعبات")}"
    else -> "${arabicNum(count)} ${Say.g("لاعب", "لاعبة")}"
}

class AppState(val api: Api) {
    var screen by mutableStateOf<Screen>(if (api.signedIn) Screen.Home else Screen.Auth)

    /**
     * Where settings should open when it is opened from somewhere other than its own gear.
     * "account" from the profile, so "edit name and photo" lands on the page that edits them
     * instead of one tap short of it. Cleared as soon as settings reads it.
     */
    var settingsStartPage by mutableStateOf<String?>(null)
    var signedIn by mutableStateOf(api.signedIn)
    var state by mutableStateOf<RoomState?>(null)
    var rooms by mutableStateOf<List<PublicRoom>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var name by mutableStateOf(api.displayName ?: "")
    var avatar by mutableStateOf(api.avatar)
    var gender by mutableStateOf(api.gender)
        private set

    /** The owner's verification mark for this account, read from the server on every profile load. */
    var verified by mutableStateOf(false)

    /** The owner's panel. The server decides this; the app only draws it. */
    var isAdmin by mutableStateOf(false)

    /**
     * True while a session that was already on the phone is being read for the first time. The home
     * screen is not shown during that window: a name that has not arrived yet is not the player, and
     * the panel must not appear before the server has said who he is.
     */
    var identityLoading by mutableStateOf(false)
        private set

    /**
     * Why the identity could not be read, when it could not: a dead session is not the same as a
     * bad network, and the app says which one it is instead of guessing.
     */
    var identityFailure by mutableStateOf<ProfileFailure?>(null)
        private set

    /**
     * Set when the server refuses a room because this build is two published releases behind. The
     * screen it opens names the two versions and offers the in-app updater - it is not a generic
     * network error.
     */
    var roomVersionBlocked by mutableStateOf(false)
    var roomBlockedLatest by mutableStateOf<String?>(null)
    var roomBlockedMinimum by mutableStateOf<String?>(null)

    fun closeRoomBlocked() { roomVersionBlocked = false }

    /**
     * Which session the app is on. Every read carries the number it started with, so an answer that
     * arrives after signing out - or after another account signed in - is dropped instead of being
     * written onto the new account.
     */
    private val sessions = SessionGen()
    private var lastFailure: ProfileFailure? = null

    /**
     * The last answer the server gave about the two marks. A read that fails leaves them exactly as
     * they were, so a network blip on the way in cannot hide the panel or the badge until the next
     * sign-in; only a real answer - yes or no - changes them.
     */
    private val marks = ProfileMarks()

    /** Reads the two marks out of a profile answer and shows them. A key that is not there is not a no. */
    private fun applyMarks(p: JSONObject) {
        marks.read(
            if (p.has("admin")) p.optBoolean("admin", false) else null,
            if (p.has("verified")) p.optBoolean("verified", false) else null
        )
        isAdmin = marks.isAdmin
        verified = marks.isVerified
    }
    var adminOpen by mutableStateOf(false)
    var adminResults by mutableStateOf<List<AdminPlayer>>(emptyList())
    var adminNote by mutableStateOf<String?>(null)
    var adminLog by mutableStateOf<List<AdminLogRow>>(emptyList())
    var adminLogMore by mutableStateOf(false)
    var announcementsHistory by mutableStateOf<List<Announcement>>(emptyList())

    /** The broadcast waiting to be shown on top of whatever screen he is on. */
    var pendingAnnouncement by mutableStateOf<Announcement?>(null)

    /** The copy follows the gender on the profile: every «اعمل» becomes «اعملي» for a girl. */
    fun applyGender(g: String?) { gender = g; Say.sync(g) }

    init {
        // Before anyone signs in: the sign-in screen speaks in the voice of the last account that
        // picked a gender on this phone. No account yet means masculine, the default.
        Say.sync(api.gender)
    }
    var email by mutableStateOf(api.email ?: "")
    var balance by mutableStateOf(100)
    var needsCode by mutableStateOf(false)
    // A taken name stops the player here: nothing else works until it changes.
    var nameBlocked by mutableStateOf(false)
    // The update check, visible to the player: what this build is and what the server has.
    var latestVersion by mutableStateOf(0)
    var latestName by mutableStateOf("")
    var updateChecked by mutableStateOf(false)
    // A check that failed is not the same answer as "you are up to date".
    var updateCheckFailed by mutableStateOf(false)
    // The short Latin token naming why the last check failed, shown next to the Arabic line.
    var updateFailToken by mutableStateOf("")
    var checkRequested by mutableStateOf(0)
    /** The update card only appears when he asked for it (Settings, or tapping the notification).
     *  The news itself arrives as a system notification in the shade, never as a card in the game. */
    var showUpdateCard by mutableStateOf(false)
    /** Set when the player came from the update notification: the download starts by itself,
     *  exactly as if he had pressed the button inside the box. */
    var autoStartUpdate by mutableStateOf(false)

    // Friends and Coins, as the server reports them: nothing here is computed in the app.
    var friends by mutableStateOf<List<Friend>>(emptyList())
    var blockedFriends by mutableStateOf<List<Friend>>(emptyList())
    // People who asked to be his friend: he answers with add back or ignore.
    var friendRequests by mutableStateOf<List<Friend>>(emptyList())
    var friendSendAmount by mutableStateOf(20)
    var friendDailyAmount by mutableStateOf(100)
    var dailyAvailable by mutableStateOf(false)
    var friendsLoaded by mutableStateOf(false)
    /** The one sounds setting. Settings and the room both read this and both write it, so turning
     *  the sound off anywhere turns it off everywhere. */
    var soundsOn by mutableStateOf(api.soundsOn); private set
    /** The categories the server actually has words for. Read from the server, remembered offline. */
    var wordCategories by mutableStateOf(api.cachedCategories())
    var selectedFriends by mutableStateOf<Set<String>>(emptySet())
    var friendNote by mutableStateOf<String?>(null)
    // The public id every player has, his own shown on his profile.
    var myPlayerId by mutableStateOf("")
    // Search first, then add from the result: the row already is the person.
    var searchResults by mutableStateOf<List<PlayerHit>>(emptyList())
    var searchQuery by mutableStateOf("")
    var searched by mutableStateOf(false)

    // Contact the developer: the message is stored first, then sent. Nothing claims it arrived
    // unless the server says it did.
    var contactSending by mutableStateOf(false)
    var contactSent by mutableStateOf(false)
    var contactError by mutableStateOf<String?>(null)

    fun clearContact() { contactError = null; contactSent = false }

    fun sendContact(name: String, phone: String, body: String) {
        if (contactSending) return
        contactSending = true; contactError = null
        scope.launch {
            try {
                api.function("contact", JSONObject().put("name", name).put("phone", phone).put("body", body))
                contactSent = true
            } catch (e: Throwable) {
                contactError = when {
                    e is com.mozian.imposter.data.ApiException && e.key.contains("too_many") ->
                        Say.g("بعتها كتير. استنى شوية وجرّب تاني.", "بعتها كتير. استني شوية وجرّبي تاني.")
                    e is com.mozian.imposter.data.ApiException && e.key.contains("name_short") ->
                        Say.g("اكتب اسمك.", "اكتبي اسمك.")
                    e is com.mozian.imposter.data.ApiException && e.key.contains("phone_bad") ->
                        "رقم الموبايل مش مظبوط."
                    e is com.mozian.imposter.data.ApiException && e.key.contains("body_short") ->
                        Say.g("اكتب رسالتك.", "اكتبي رسالتك.")
                    e is com.mozian.imposter.data.ApiException && e.key.contains("body_long") ->
                        "الرسالة طويلة أوي."
                    e is com.mozian.imposter.data.ApiException && (e.code == 502 || e.code == 503) ->
                        Say.g("الرسالة اتسجلت بس مش اتبعتت دلوقتي. جرّب تاني بعد شوية.", "الرسالة اتسجلت بس مش اتبعتت دلوقتي. جرّبي تاني بعد شوية.")
                    else -> Say.g("معرفناش نبعت الرسالة. جرّب تاني.", "معرفناش نبعت الرسالة. جرّبي تاني.")
                }
            } finally {
                contactSending = false
            }
        }
    }

    // The one-time welcome. The server decides who gets it and credits the coins; the app only
    // shows what it was told, and the notice closes itself a minute later or when it is tapped away.
    var welcome by mutableStateOf<String?>(null)
    var welcomeLeft by mutableStateOf(60)
    /** How long the notice was set for, so the bar starts full whatever the length is. */
    var welcomeTotal by mutableStateOf(60)
    private var welcomeJob: Job? = null

    fun claimWelcome() = run({
        api.rpc("imp_welcome_claim", JSONObject())
    }, { applyWelcome(it) })

    /**
     * The same ask, made every time the name settles: right after sign-in, and right after the name
     * is set or changed. It used to run only when the home screen happened to compose, so a player
     * whose name was set after that moment never got the gift. The server grants once per account
     * and answers "show: false" on every later call, so repeating it is harmless. A failure here is
     * silent: the player is doing something else and must not see an error for it.
     */
    fun claimWelcomeQuietly() = quiet({
        api.rpc("imp_welcome_claim", JSONObject())
    }, { applyWelcome(it) })

    private fun applyWelcome(r: JSONObject) {
        if (!r.optBoolean("show")) return
        welcome = r.optString("text")
        welcomeLeft = 60
        refreshBalance()
        welcomeJob?.cancel()
        welcomeJob = scope.launch {
            while (welcomeLeft > 0 && welcome != null) {
                delay(1000)
                welcomeLeft -= 1
            }
            welcome = null
        }
    }

    fun dismissWelcome() {
        welcomeJob?.cancel()
        welcome = null
    }

    /**
     * The update reward and the daily gift use the same notice as the welcome, with their own
     * lifetime: the update reward a minute like the welcome, the daily gift five seconds.
     */
    fun showNotice(text: String, seconds: Int) {
        welcome = text
        welcomeLeft = seconds
        welcomeTotal = seconds
        refreshBalance()
        welcomeJob?.cancel()
        welcomeJob = scope.launch {
            while (welcomeLeft > 0 && welcome != null) {
                delay(1000)
                welcomeLeft -= 1
            }
            welcome = null
        }
    }

    /** 40 coins for landing on a new build, said out loud instead of only moving the balance. */
    /**
     * The update reward: 40 coins for each version he lands on, once. It is asked for only after the
     * server has confirmed who he is, it is tried twice instead of once, and a lost answer is logged
     * instead of swallowed. The single credit is the server's: the row (user, version) is unique, so
     * a second report of the same version pays nothing.
     */
    private var rewardAsked = false

    fun claimUpdateReward() {
        if (rewardAsked || !api.signedIn) return
        rewardAsked = true
        val gen = sessions.current
        scope.launch {
            repeat(2) { i ->
                val r = try {
                    api.rpc("imp_update_reward", JSONObject().put("p_version", com.mozian.imposter.BuildConfig.VERSION_CODE))
                } catch (_: Throwable) { null }
                if (r != null) {
                    val version = com.mozian.imposter.BuildConfig.VERSION_CODE
                    val paid = r.optBoolean("paid")
                    val already = r.optString("reason") == "already_paid"
                    val coins = r.optInt("coins", 0)
                    if (sessions.accepts(gen, api.signedIn)) {
                        balance = r.optInt("balance", balance)
                        // A credit whose answer was lost still gets its one message on the next
                        // launch: the server says already_paid, the phone says it never said it.
                        if (RewardNoticeRule.announce(paid, already, coins, api.rewardShownVersion() == version)) {
                            rewardNotice(coins)
                            api.markRewardShown(version)
                        }
                    }
                    return@launch
                }
                if (i == 0) delay(2_000)
            }
            android.util.Log.w("imposter", "update reward not claimed this launch")
        }
    }

    /**
     * The update reward said out loud: the server's own amount, for thirty seconds, from the moment
     * it appears. It shows on the first launch after updating, as soon as the account is confirmed
     * and the credit is real.
     */
    fun rewardNotice(coins: Int) = showNotice(
        Say.g("خدت ${arabicNum(coins)} كوين عشان حدّثت اللعبة 🎉",
              "خدتي ${arabicNum(coins)} كوين عشان حدّثتي اللعبة 🎉"), 30)

    /**
     * The daily gift. While he is inside a room it waits: nothing is shown there, and it appears the
     * moment he is back out.
     */
    private var dailyPending: String? = null
    fun dailyNotice(coins: Int) {
        val text = Say.g("خدت هدية النهاردة: ${arabicNum(coins)} كوين 🎁",
                         "خدتي هدية النهاردة: ${arabicNum(coins)} كوين 🎁")
        if (screen is Screen.Room) { dailyPending = text; return }
        showNotice(text, 5)
    }

    /** Called whenever the screen changes, so a gift that waited in a room is shown right after. */
    fun flushDailyNotice() {
        val t = dailyPending ?: return
        if (screen is Screen.Room) return
        dailyPending = null
        showNotice(t, 5)
    }

    /**
     * A gift sent from outside the game: a row on the server plus a notification. It is claimed the
     * same way the welcome is, so both show through the same overlay. Only one notice is ever on
     * screen, so if the welcome is still up the gift waits for it to go and then asks again. The
     * server answers "show: false" when there is nothing waiting, so asking often is harmless.
     */
    private var giftWait: Job? = null

    fun claimGift() {
        if (welcome != null) {
            giftWait?.cancel()
            giftWait = scope.launch {
                while (welcome != null) delay(500)
                claimGift()
            }
            return
        }
        quiet({ api.rpc("imp_gift_claim", JSONObject()) }, {
            if (it.optBoolean("show")) Sounds.play(com.mozian.imposter.R.raw.s_gift)
            applyWelcome(it)
        })
    }

    fun requestUpdateCheck() {
        updateChecked = false
        checkRequested++
    }

    init { Sounds.enabled = api.soundsOn }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var poll: Job? = null

    fun clearError() { error = null }

    private fun fail(e: Throwable) {
        // A build with no backend address is a mistake in the build, never news for a player:
        // it goes to the log and no red banner ever reaches the screen.
        if (e is ApiException && e.key == "not_configured") {
            android.util.Log.e("imposter", "build has no backend configuration")
            return
        }
        // The screen only ever gets a plain sentence. The cause goes to the log, where it belongs:
        // a player must never read a code, a token or an HTTP status.
        if (e is ApiException) {
            android.util.Log.e("imposter", "api failed: ${e.code} ${e.key} ${failureToken(e)}")
            if (RoomRefusal.isUpdateRequired(e.key)) {
                // the door refused the version, not the player: say exactly that, and offer the
                // updater the game already has
                roomVersionBlocked = true
                return
            }
            error = arabicError(e.key)
        } else {
            android.util.Log.e("imposter", "call failed ${failureToken(e)}", e)
            error = Say.g("النت مش متاح، جرّب تاني", "النت مش متاح، جرّبي تاني")
        }
    }

    /**
     * One profile answer, applied in one go. The name, the player id, the photo, the balance and the
     * two marks all come from the same reply, so the screen can never show a name from one answer
     * next to a panel or a badge from another.
     */
    private fun applyIdentity(p: JSONObject) {
        val newName = p.str("display_name").orEmpty()
        val newPlayerId = p.str("player_id")
        val newAvatar = p.str("avatar")
        val newBalance = p.optInt("balance", balance)
        applyMarks(p)                       // verified + admin, from this same reply
        if (newName.isNotBlank()) name = newName
        if (!newPlayerId.isNullOrBlank()) myPlayerId = newPlayerId
        newAvatar?.let { avatar = it }
        applyGender(p.str("gender"))
        balance = newBalance
        email = api.email ?: email
    }

    private fun applyProfile(p: JSONObject) {
        applyIdentity(p)
        claimUpdateReward()
        val n = p.str("display_name")
        if (n.isNullOrBlank()) {
            screen = Screen.Settings
        } else {
            homeOrRoom()
            claimWelcomeQuietly()
            claimGift()
        }
    }

    /**
     * The first read of a session that was already on the phone when the app opened: the name, the
     * photo, the balance and the two marks. The panel used to be missed here altogether, which is
     * why it came back only after signing out and in again. A failed first read retries on its own
     * instead of leaving the visit without the panel and the badge.
     */
    fun restoreProfile(attempts: Int = ProfileBoot.ATTEMPTS) {
        if (identityLoading) return
        // The quarter of an hour comes first, before any profile is read: an expired session is
        // signed out on its own, and no identity is restored onto it. This does not depend on the
        // activity reporting ON_START first, which is what keeps the rule true on a cold reopen.
        if (api.signedIn && Session.expired(api.backgroundStopAt(), System.currentTimeMillis())) {
            api.clearBackground()
            clearError()          // no "your session ended" line: the login page speaks for itself
            signOut()
            screen = Screen.Auth
            return
        }
        val gen = sessions.current
        identityLoading = true
        identityFailure = null
        scope.launch {
            fun mine() = sessions.accepts(gen, api.signedIn)
            var answered = false
            val first = readProfileOnce()
            if (first != null && mine()) { applyIdentity(first); answered = true; claimUpdateReward() }
            // A dead session is not retried: no number of tries brings a refresh token back.
            val deadSession = lastFailure == ProfileFailure.Session
            if (!answered && !deadSession) {
                val later = ProfileBoot.firstAnswer(attempts) { readProfileOnce() }
                if (later != null && mine()) { applyIdentity(later); answered = true }
            }
            if (!mine()) return@launch
            if (answered) { identityFailure = null }
            else if (deadSession || lastFailure == ProfileFailure.Session) {
                // The session is gone: no screen of its own and no message. Straight to the login
                // page, exactly like the quarter-of-an-hour rule does.
                clearError()
                signOut()
                screen = Screen.Auth
                identityFailure = null
                identityLoading = false
                return@launch
            } else {
                identityFailure = ProfileFailure.Network
            }
            // The gate opens on a real answer and on nothing else. A cached name is not an answer:
            // the name and the two marks come from the same reply, so showing the name alone is
            // exactly the "my name is right but the panel is gone" state he reported.
            identityLoading = IdentityGate.mustWait(answered)
        }
    }

    /** The retry the player asks for himself when the read failed. */
    fun retryIdentity() { if (!identityLoading) restoreProfile() }

    private fun readProfileOnce(): JSONObject? = try {
        lastFailure = null
        api.rpc("imp_profile", JSONObject())
    } catch (e: Throwable) {
        lastFailure = if (e is ApiException) ProfileBoot.failureFor(e.code, e.key) else ProfileFailure.Network
        null
    }

    /** A quiet re-read of the two marks, so a slow first read heals without signing out. */
    fun refreshMarks() {
        val gen = sessions.current
        quiet({ api.rpc("imp_profile", JSONObject()) }, { if (sessions.accepts(gen, api.signedIn)) applyMarks(it) })
    }

    /** A background refresh: no busy flag, no error banner, just the newest answer if it arrives. */
    private fun <T> quiet(block: () -> T, after: (T) -> Unit = {}) {
        scope.launch { try { after(block()) } catch (_: Throwable) {} }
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
                    error = Say.g("بعتنالك كود على إيميلك، اكتبه تحت.", "بعتنالك كود على إيميلك، اكتبيه تحت.")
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
                name = newName.trim(); applyGender(newGender); avatar = newAvatar
                nameBlocked = false
                claimWelcomeQuietly()
                done()
            } catch (e: Throwable) {
                if (e is com.mozian.imposter.data.ApiException && e.key == "name_taken") {
                    nameBlocked = true
                    error = Say.g("الاسم ده متاخد. اختار اسم تاني عشان تكمل.", "الاسم ده متاخد. اختاري اسم تاني عشان تكملي.")
                } else fail(e)
            } finally { busy = false }
        }
    }

    fun changePassword(newPass: String, done: () -> Unit) = run({
        api.changePassword(newPass)
    }, { done() })

    /**
     * Changing the password while signed in: no code to the email at all. When the account already
     * has a password, the old one has to be right first - that is the proof it is him, and it is
     * checked by signing in with it, which is the only check the server offers.
     */
    fun changePasswordNow(current: String, newPass: String, done: () -> Unit) = run({
        if (current.isNotBlank()) {
            val mail = api.email ?: throw ApiException(400, "no_email")
            try {
                api.signIn(mail, current)
            } catch (e: ApiException) {
                // the only thing that can fail here is the old password itself
                if (e.key == "wrong_password") throw ApiException(400, "current_password_wrong")
                throw e
            }
        }
        api.changePassword(newPass)
    }, { done() })

    /** True when the phone can unlock a saved session with a fingerprint. */
    fun biometricReady(ctx: android.content.Context): Boolean =
        runCatching { com.mozian.imposter.data.Biometric.usable(ctx) }.getOrDefault(false)

    /** A fingerprint unlocks the saved session and signs in exactly as the password would. */
    fun biometricSignIn(activity: androidx.fragment.app.FragmentActivity) {
        clearError()
        com.mozian.imposter.data.Biometric.prompt(activity) { rt ->
            if (rt == null) return@prompt
            run({
                api.signInWithRefresh(rt)
                api.rpc("imp_profile", JSONObject())
            }, {
                signedIn = true
                email = api.email ?: email
                applyProfile(it)
            })
        }
    }

    /** Opens Google in the browser; the answer comes back on imposter://auth/callback. */
    /** Set by the activity: an auth tab that closes itself and hands the redirect back. */
    var googleAuthLauncher: ((String) -> Unit)? = null

    fun startGoogleAuth(ctx: android.content.Context) {
        clearError()
        openAuth(ctx, runCatching { api.googleAuthUrl() }.getOrNull())
    }

    /** Attaches Google to the account already signed in. The same browser round trip, same deep link. */
    fun linkGoogle(ctx: android.content.Context) {
        clearError()
        val url = try { api.linkGoogleUrl() } catch (e: Throwable) { fail(e); null }
        if (url != null) openAuth(ctx, url)
    }

    private fun openAuth(ctx: android.content.Context, urlIn: String?) {
        val url = urlIn ?: return
        try {
            val launch = googleAuthLauncher
            if (launch != null) {
                // An auth tab closes itself when the redirect lands. If the browser on this
                // phone cannot do it, fall through to a tab that is not kept in the back stack.
                try { launch(url); return } catch (e: Throwable) {
                    android.util.Log.e("imposter", "auth tab not available, using a plain tab", e)
                }
            }
            // Fallback for a browser without auth tab support: a tab that is not kept in the
            // back stack, so leaving it finishes it instead of leaving a browser page behind.
            val tab = androidx.browser.customtabs.CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            tab.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NO_HISTORY)
            tab.launchUrl(ctx, android.net.Uri.parse(url))
        } catch (e: Throwable) {
            try {
                val i = android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url))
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
        if (!failure.isNullOrBlank()) { error = Say.g("جوجل ما وافقش على الدخول، جرّب تاني", "جوجل ما وافقش على الدخول، جرّبي تاني"); return }
        val access = q.getQueryParameter("access_token")
        if (access.isNullOrBlank()) { error = Say.g("الدخول بجوجل ما رجعش كامل، جرّب تاني", "الدخول بجوجل ما رجعش كامل، جرّبي تاني"); return }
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

    /** The id and the name as the server has them, for the profile page. */
    fun refreshProfile() = run({
        api.rpc("imp_profile", JSONObject())
    }, { p ->
        applyMarks(p)
        myPlayerId = p.str("player_id") ?: myPlayerId
        balance = p.optInt("balance", balance)
        p.str("display_name")?.takeIf { it.isNotBlank() }?.let { name = it }
        p.str("avatar")?.let { avatar = it }
    })

    fun refreshBalance() {
        scope.launch {
            try {
                val r = api.rpc("imp_balance", JSONObject())
                balance = r.optInt("balance", balance)
                // the same call is what claims the day's gift, so this is where it is announced
                if (r.optBoolean("daily_granted")) dailyNotice(r.optInt("daily_coins", 100))
            } catch (_: Throwable) {}
        }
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
        // signOut keeps the gender on the phone, so the sign-in screen keeps his voice
        marks.reset(); isAdmin = false; verified = false
        sessions.next(); identityLoading = false; identityFailure = null
        signedIn = false; state = null; rooms = emptyList(); applyGender(api.gender); screen = Screen.Auth
    }

    // Deleting the account for good. The server removes the account and everything inside it, so
    // nothing of it can come back; the same address signing in later starts a brand-new account.
    var accountDeleted by mutableStateOf(false)

    fun deleteAccount() = run({
        api.rpc("imp_delete_account", JSONObject())
    }, {
        stopPolling()
        api.signOut()
        // a deleted account leaves nothing behind on the phone, fingerprint copy included
        api.forgetBiometric()
        api.forgetDeviceGender()
        signedIn = false; state = null; rooms = emptyList()
        friends = emptyList(); blockedFriends = emptyList(); friendRequests = emptyList()
        selectedFriends = emptySet(); searchResults = emptyList(); searchQuery = ""; searched = false
        friendsLoaded = false; friendNote = null; balance = 0; name = ""; myPlayerId = ""
        avatar = null; marks.reset(); isAdmin = false; verified = false; sessions.next(); applyGender(null); welcome = null
        accountDeleted = true
        screen = Screen.Auth
    })

    /**
     * The chips come from the server, so a category can be added or dropped without a new build.
     * Names and counts only; the words themselves never travel until a round draws one.
     */
    fun loadCategories() = quiet({
        val a = api.rpcArray("imp_categories", JSONObject())
        val out = ArrayList<String>()
        for (i in 0 until a.length()) {
            val n = a.optJSONObject(i)?.optString("name").orEmpty()
            if (n.isNotBlank()) out.add(n)
        }
        out
    }, { list ->
        if (list.isNotEmpty()) { wordCategories = list; api.saveCategories(list) }
    })

    fun refreshRooms() = run({
        Parse.publicRooms(api.rpcArray("imp_public_rooms", JSONObject()))
    }, { rooms = it })

    fun createRoom(roomName: String, mode: String, seconds: Int, password: String?, isPublic: Boolean,
                   maxPlayers: Int = 12, imposterCount: Int = 1,
                   categories: List<String> = emptyList()) = run({
        api.rpc("imp_create_room_v", JSONObject()
            .put("p_name", roomName.ifBlank { "روم" })
            .put("p_mode", mode)
            .put("p_version", com.mozian.imposter.BuildConfig.VERSION_CODE)
            .put("p_round_seconds", seconds)
            .put("p_password", password ?: JSONObject.NULL)
            .put("p_is_public", isPublic)
            .put("p_max_players", maxPlayers)
            .put("p_imposter_count", imposterCount)
            // No pick means every category: the server draws from the whole list.
            .put("p_categories", if (categories.isEmpty()) JSONObject.NULL else org.json.JSONArray(categories)))
    }, {
        val id = it.optString("room_id")
        api.saveRoom(id)
        enter(id)
    })

    fun joinRoom(code: String, password: String?) = run({
        val r = api.rpc("imp_join_room_v", JSONObject()
            .put("p_code", code.trim().uppercase())
            .put("p_password", password ?: JSONObject.NULL)
            .put("p_version", com.mozian.imposter.BuildConfig.VERSION_CODE))
        // a wrong room password comes back as an answer so the server can count the try
        if (r.optString("error") == "wrong_password") throw ApiException(400, "wrong_password")
        r
    }, {
        val id = it.optString("room_id")
        api.saveRoom(id)
        enter(id)
    })

    fun enter(roomId: String) {
        screen = Screen.Room(roomId)
        startPolling(roomId)
    }

    /** Back out of the room screen but stay in the room: the owner keeps the room and his seat. */
    /** The rooms list, on its own screen: the home only carries the button and the count. */
    fun openRooms() {
        clearError()
        screen = Screen.Rooms
        refreshRooms()
    }

    /** The profile's "edit name and photo": straight to the account page, not the settings list. */
    fun openAccount() { settingsStartPage = "account"; screen = Screen.Settings }

    fun openFriends() {
        searchQuery = ""; searchResults = emptyList(); searched = false
        clearError()
        friendNote = null
        selectedFriends = emptySet()
        screen = Screen.Friends
        loadFriends()
    }

    // Inviting a friend into a room: the server holds the invite, the friend answers it in the app.
    var myRooms by mutableStateOf<List<MyRoom>>(emptyList())
    var invites by mutableStateOf<List<Invite>>(emptyList())
    var invitePickerFor by mutableStateOf<Friend?>(null)
    var invitePickerRooms by mutableStateOf<List<MyRoom>>(emptyList())

    fun inviteFriend(f: Friend) {
        // A friend already sitting in a room hears that instead of an invite.
        if (f.inRoom) {
            friendNote = "${f.name} في روم دلوقتي، مش هينفع تدعوه."
            return
        }
        inviteFriendInRoom(f)
    }

    private fun inviteFriendInRoom(f: Friend) = run({
        Parse.myRooms(api.rpcArray("imp_my_rooms", JSONObject()))
    }, { rooms ->
        myRooms = rooms
        when {
            rooms.isEmpty() -> friendNote = Say.g("اعمل روم الأول، وبعدين ابعتله دعوة.", "اعملي روم الأول، وبعدين ابعتيليه دعوة.")
            rooms.size == 1 -> sendInvite(f.id, rooms[0].id, f.name)
            else -> { invitePickerRooms = rooms; invitePickerFor = f }
        }
    })

    fun sendInvite(friendId: String, roomId: String, friendName: String = "") = run({
        api.rpc("imp_invite_send", JSONObject().put("p_room_id", roomId).put("p_to_id", friendId))
    }, { r ->
        invitePickerFor = null
        val err = r.optString("error")
        friendNote = when {
            err == "in_room" -> "${r.str("name") ?: friendName} في روم دلوقتي، مش هينفع تدعوه."
            err == "invites_off" -> Say.g("${r.str("name") ?: friendName} قافل الدعوات دلوقتي.",
                                          "${r.str("name") ?: friendName} قافلة الدعوات دلوقتي.")
            err.isNotEmpty() -> Say.g("معرفناش نبعت الدعوة. جرّب تاني.", "معرفناش نبعت الدعوة. جرّبي تاني.")
            else -> "بعتنا الدعوة لـ ${r.str("name") ?: friendName}."
        }
    })

    fun loadInvites() = quiet({
        Parse.invites(api.rpcArray("imp_invites_pending", JSONObject()))
    }, { invites = it })

    fun answerInvite(id: Long, accept: Boolean) = run({
        api.rpc("imp_invite_answer_v", JSONObject().put("p_id", id).put("p_accept", accept)
            .put("p_version", com.mozian.imposter.BuildConfig.VERSION_CODE))
    }, { r ->
        invites = invites.filter { it.id != id }
        if (accept) {
            val roomId = r.optString("room_id")
            if (roomId.isNotBlank()) { api.saveRoom(roomId); enter(roomId) }
            else friendNote = when (r.optString("error")) {
                "in_room" -> Say.g("إنت في روم تانية خلاص.", "إنتي في روم تانية خلاص.")
                "room_full" -> "الروم اتملت."
                else -> "الروم خلصت خلاص."
            }
        } else friendNote = Say.g("رفضت الدعوة.", "رفضتي الدعوة.")
    })

    fun loadInviteOutcomes() = quiet({
        api.rpcArray("imp_invite_outcomes", JSONObject())
    }, { a ->
        val o = if (a.length() > 0) a.optJSONObject(0) else null
        if (o != null) {
            val nm = o.str("name") ?: "صاحبك"
            friendNote = if (o.optString("status") == "accepted") "$nm قبل الدعوة ودخل الروم." else "$nm رفض الدعوة."
        }
    })

    fun backToHome() {
        stopPolling()
        state = null
        screen = Screen.Home
    }

    /** After a sign-in or a relaunch: straight back into the room he was in, if it is still alive. */
    fun homeOrRoom() {
        val id = api.lastRoom
        if (id.isNullOrBlank()) { screen = Screen.Home; return }
        enter(id)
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

    private fun applyFriends(d: FriendsData) {
        friends = d.friends
        blockedFriends = d.blocked
        friendRequests = d.requests
        friendSendAmount = d.sendAmount
        friendDailyAmount = d.dailyAmount
        dailyAvailable = d.dailyAvailable
        balance = d.balance
        if (d.myName.isNotBlank()) name = d.myName
        d.myPlayerId?.let { myPlayerId = it }
        friendsLoaded = true
        // a selection keeps every friend still on the list: whether he may receive today is the
        // server's answer when the coins are sent, not a reason to drop the pick silently
        selectedFriends = selectedFriends.filter { id -> d.friends.any { it.id == id } }.toSet()
    }

    fun loadFriends() = run({
        val data = Parse.friends(api.rpc("imp_friends_list", JSONObject()))
        // the invite button only exists while he has a room open, so the rooms come with the list
        val rooms = try { Parse.myRooms(api.rpcArray("imp_my_rooms", JSONObject())) } catch (e: Throwable) { myRooms }
        data to rooms
    }, { (data, rooms) -> myRooms = rooms; applyFriends(data) })

    /** Looks players up by name as he types; two letters is the shortest useful search. */
    fun searchPlayers(q: String) {
        searchQuery = q
        val query = q.trim()
        if (query.length < 2) { searchResults = emptyList(); searched = false; return }
        scope.launch {
            try {
                searchResults = Parse.playerHits(api.rpcArray("imp_player_search", JSONObject().put("p_q", query)))
                searched = true
            } catch (e: Throwable) {
                searchResults = emptyList(); searched = true
            }
        }
    }

    /** Re-runs the search that is on screen, so a block or an unblock shows in the row at once. */
    fun refreshSearch() {
        val q = searchQuery
        if (q.trim().length >= 2) searchPlayers(q)
    }

    /** Adding is a request until the other side answers: "friends" only when he adds back. */
    fun addFriendById(id: String) = run({
        val r = api.rpc("imp_friend_add_by_id", JSONObject().put("p_user", id))
        r.optString("status") to Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, { pair ->
        applyFriends(pair.second)
        refreshSearch()
        friendNote = when (pair.first) {
            "friends" -> "بقى في قايمة أصدقائك"
            "already" -> "ده صاحبك من قبل"
            else -> "اتبعتله طلب صداقة، أول ما يرد هتبقوا أصحاب"
        }
    })

    /** The other answer to a request: it disappears and nothing becomes a friendship. */
    fun ignoreFriend(id: String) = run({
        api.rpc("imp_friend_ignore", JSONObject().put("p_user", id))
        Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, {
        applyFriends(it)
        refreshSearch()
        friendNote = "اتجاهل"
    })

    fun addFriend(username: String, done: () -> Unit = {}) = run({
        val r = api.rpc("imp_friend_add", JSONObject().put("p_name", username.trim()))
        r.optString("status") to Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, { pair ->
        applyFriends(pair.second)
        refreshSearch()
        friendNote = when (pair.first) {
            "friends" -> "بقى في قايمة أصدقائك"
            "already" -> "ده صاحبك من قبل"
            else -> "اتبعتله طلب صداقة، أول ما يرد هتبقوا أصحاب"
        }
        done()
    })

    /** Take back a request he sent: the row goes, and the other player is never told. */
    fun cancelFriendRequest(id: String) = run({
        api.rpc("imp_friend_remove", JSONObject().put("p_user", id))
        Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, {
        applyFriends(it)
        refreshSearch()
        friendNote = "اتلغى الطلب، مش هيوصله حاجة"
    })

    /** Leaving the friends screen forgets what was searched: the field starts empty next time. */
    fun clearFriendSearch() {
        searchQuery = ""
        searchResults = emptyList()
        searched = false
    }

    /** Off my list only: we can still share a room and still send rooms to each other. */
    fun removeFriend(id: String) = run({
        api.rpc("imp_friend_remove", JSONObject().put("p_user", id))
        Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, {
        applyFriends(it)
        refreshSearch()
        friendNote = "شلناه من قايمتك، لسه تقدروا تلعبوا مع بعض"
    })

    /** Mutual: after this neither one sees the other, and no room can hold both. */
    fun blockFriend(id: String) = run({
        api.rpc("imp_friend_block", JSONObject().put("p_user", id))
        Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, {
        applyFriends(it)
        refreshSearch()
        friendNote = "اتعمل بلوك، مش هتشوفوا بعض تاني"
    })

    fun unblockFriend(id: String) = run({
        api.rpc("imp_friend_unblock", JSONObject().put("p_user", id))
        Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, { applyFriends(it); refreshSearch(); friendNote = "اتفك البلوك" })

    fun toggleFriend(id: String) {
        selectedFriends = if (id in selectedFriends) selectedFriends - id else selectedFriends + id
    }

    /** Every friend on the list, whatever the server will say about each one when they are sent. */
    fun selectAllFriends() {
        selectedFriends = friends.map { it.id }.toSet()
    }

    fun clearFriendSelection() { selectedFriends = emptySet() }

    /** The little 20 chip on a friend's row: send to that one friend now. */
    fun sendCoinsTo(id: String) {
        selectedFriends = setOf(id)
        sendCoins()
    }

    /** One friend or the whole selection in a single call; the server decides who is due. */
    fun sendCoins() = run({
        val ids = org.json.JSONArray()
        selectedFriends.forEach { ids.put(it) }
        val r = api.rpc("imp_coin_send", JSONObject().put("p_users", ids))
        r to Parse.friends(api.rpc("imp_friends_list", JSONObject()))
    }, { pair ->
        val r = pair.first
        val names = friends.associate { it.id to it.name }
        applyFriends(pair.second)
        val sent = r.optInt("sent")
        val amount = arabicNum(r.optInt("amount", 20))
        // The reasons are counted apart from the words: one short line comes out of them, never a
        // sentence with a name inside it, which is what used to get scrambled.
        var waits = 0
        val others = ArrayList<String>()
        val skipped = r.optJSONArray("skipped")
        if (skipped != null) for (i in 0 until skipped.length()) {
            val o = skipped.optJSONObject(i) ?: continue
            val who = names[o.optString("id")] ?: "لاعب"
            when (o.optString("reason")) {
                "wait" -> waits++
                "not_friend" -> others.add("\u2066$who\u2069 مش من أصدقائك")
                "blocked" -> others.add("\u2066$who\u2069 محجوب")
                "self" -> others.add(Say.g("\u2066$who\u2069 ده أنت", "\u2066$who\u2069 دي إنتي"))
                else -> others.add("\u2066$who\u2069 متخطّى")
            }
        }
        val head = if (sent > 0) "اتبعت $amount \u2066Coin\u2069 لـ ${arabicNum(sent)}" else "مفيش حد اتبعتله"
        friendNote = when {
            others.isNotEmpty() -> head + " · " + others.joinToString(" · ")
            waits == 0 -> head
            // everybody he picked already had coins today: one short line, no names
            sent == 0 -> "خلاص كده كل أصحابك خدوا كوينز النهاردة."
            // part of the list took coins: say so in the same place
            else -> "خلاص كده كل أصحابك خدوا كوينز النهاردة."
        }
        selectedFriends = emptySet()
    })

    private fun act(fn: (String) -> JSONObject) {
        val id = (screen as? Screen.Room)?.id ?: return
        scope.launch {
            try { fn(id) } catch (e: Throwable) { fail(e) }
        }
    }

    fun cancelRoom() = act { api.rpc("imp_cancel_room", JSONObject().put("p_room", it)) }
    fun startRound() = act { api.rpc("imp_start_round", JSONObject().put("p_room", it)) }

    /** How many imposters the owner wants; the server clamps it to what the player count allows. */
    fun setImposters(count: Int) = act {
        api.rpc("imp_set_imposters", JSONObject().put("p_room", it).put("p_count", count))
    }
    fun requestEarly() = act { api.rpc("imp_request_early", JSONObject().put("p_room", it)) }

    /** A player's answer to the owner's early-vote request. */
    fun consentEarly(yes: Boolean) = act {
        api.rpc("imp_early_consent", JSONObject().put("p_room", it).put("p_yes", yes))
    }
    fun submitAnswer(text: String) = act { api.rpc("imp_submit_answer", JSONObject().put("p_room", it).put("p_text", text)) }
    fun vote(target: String) = act { api.rpc("imp_cast_vote", JSONObject().put("p_room", it).put("p_target", target)) }
    fun guess(text: String) = act { api.rpc("imp_submit_guess", JSONObject().put("p_room", it).put("p_text", text)) }
    fun sendPhrase(phraseId: Long) = act { api.rpc("imp_send_phrase", JSONObject().put("p_room", it).put("p_phrase_id", phraseId)) }

    /** The written chat of the together room: he says the word out loud, and types whatever else. */
    fun sendChat(text: String) = act { api.rpc("imp_send_message", JSONObject().put("p_room", it).put("p_text", text)) }

    /** Hand the turn to the next player without writing: together rooms only, and only on his turn. */
    fun passTurn() = act { api.rpc("imp_pass_turn", JSONObject().put("p_room", it)) }

    /** The in-room switch: all five sounds off, or back on. */
    fun setSounds(on: Boolean) { soundsOn = on; api.saveSounds(on); Sounds.enabled = on }

    // ---------------------------------------------------------------- admin panel

    /** Search any player in the game, by name or by the number friends type. Admin only, server side. */
    fun adminSearch(q: String) {
        adminNote = null
        scope.launch {
            runCatching { api.rpcArray("imp_admin_search", JSONObject().put("p_query", q)) }
                .onSuccess { arr ->
                    adminResults = (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.let {
                            AdminPlayer(it.optString("id"), it.str("name") ?: "لاعب", it.str("player_id"),
                                it.optInt("balance"), it.optBoolean("verified"))
                        }
                    }
                }
                .onFailure { fail(it) }
        }
    }

    /** Coins, through the one admin entry point. The server refuses a negative balance and no reason. */
    fun adminCoins(target: String, amount: Int, reason: String, done: () -> Unit = {}) = run({
        api.rpc("imp_admin_do", JSONObject().put("p_action", "coins").put("p_target", target)
            .put("p_amount", amount).put("p_reason", reason))
    }, { r ->
        adminNote = Say.g("اتنفذ. الرصيد بقى ${arabicNum(r.optInt("after"))}.",
                          "اتنفذ. الرصيد بقى ${arabicNum(r.optInt("after"))}.")
        done()
    })

    /** The verification mark, on or off, through the same entry point and the same log. */
    fun adminVerify(target: String, on: Boolean, reason: String, done: () -> Unit = {}) = run({
        api.rpc("imp_admin_do", JSONObject().put("p_action", "verify").put("p_target", target)
            .put("p_reason", reason).put("p_detail", JSONObject().put("on", on)))
    }, {
        adminNote = if (on) "العلامة اتحطت." else "العلامة اتشالت."
        done()
    })

    /** The broadcast: stored first, then queued for every registered phone. */
    fun sendAnnouncement(title: String, body: String, done: () -> Unit = {}) = run({
        api.rpc("imp_announcement_send", JSONObject().put("p_title", title).put("p_body", body))
    }, { r ->
        adminNote = "اتبعتت لـ ${arabicNum(r.optInt("recipients"))} جهاز."
        loadAnnouncementsHistory()
        done()
    })

    fun loadAnnouncementsHistory() = quiet({
        Parse.announcements(api.rpcArray("imp_announcements_history", JSONObject()))
    }, { announcementsHistory = it })

    /** Twenty at a time, newest first; reset=false brings the page before the oldest row we hold. */
    fun loadAdminLog(reset: Boolean, action: String?) {
        val before = if (reset) null else adminLog.lastOrNull()?.id
        scope.launch {
            runCatching {
                api.rpcArray("imp_admin_log_list", JSONObject().apply {
                    put("p_limit", 20)
                    if (before != null) put("p_before", before)
                    if (action != null) put("p_action", action)
                })
            }.onSuccess { arr ->
                val page = Parse.adminLog(arr)
                adminLog = if (reset) page else adminLog + page
                adminLogMore = page.size == 20
            }.onFailure { fail(it) }
        }
    }

    /**
     * The broadcast, shown once. Polled while the app is open; a message that arrives while he is
     * playing a round waits for the result instead of covering the table.
     */
    fun loadAnnouncement() {
        if (!signedIn) return
        if (pendingAnnouncement != null) return
        scope.launch {
            runCatching { api.rpcArray("imp_announcements_pending", JSONObject()) }
                .onSuccess { arr ->
                    val first = if (arr.length() > 0) arr.optJSONObject(0) else null
                    val a = first?.let { Parse.announcement(it) } ?: return@onSuccess
                    val inRound = screen is Screen.Room && state?.round != null
                    if (!inRound) pendingAnnouncement = a
                }
        }
    }

    /** Closed by the player or by its own thirty seconds: either way it never comes back. */
    fun dismissAnnouncement() {
        val a = pendingAnnouncement ?: return
        pendingAnnouncement = null
        scope.launch { runCatching { api.rpc("imp_announcement_seen", JSONObject().put("p_id", a.id)) } }
    }

}

/**
 * The two marks the server decides - the panel and the verification badge - kept apart from the
 * screen so the rule can be tested on the JVM. A null read is "the server did not answer", which
 * leaves the last answer in place; only a real yes or no changes it.
 */
/** What a failed profile read was: a network moment worth retrying, or a session that is gone. */
enum class ProfileFailure { Network, Session }

/**
 * Which session a read belongs to. Every read carries the number it started with, so an answer that
 * arrives after signing out - or after another account signed in - is dropped instead of being
 * written onto the new account.
 */
class SessionGen {
    var current = 0
        private set

    fun next(): Int = ++current

    fun accepts(gen: Int, signedIn: Boolean): Boolean = gen == current && signedIn
}

/**
 * The launch gate for a session that was already on the phone. It opens on a confirmed profile
 * answer, never on a cached name: the name and the two marks arrive together, so a name without
 * them is the broken state the owner reported on 12 December, not a reason to show the game.
 */
object IdentityGate {
    fun mustWait(answered: Boolean, cachedName: String? = null): Boolean = !answered
}

/**
 * When the update reward is worth a message: only when the server actually paid, and only for a
 * real amount. "Already paid" and a lost answer both stay silent - the coins are not lost, the
 * server has the row.
 */
/** What a refused room entry means, kept where it can be tested without a phone. */
object RoomRefusal {
    fun isUpdateRequired(key: String): Boolean = key == "update_required"
}

object RewardNoticeRule {
    /**
     * Whether the update reward is worth one message. Paid, it is. Already paid, it is only worth it
     * when this phone never announced that version - which is exactly the case where the credit
     * landed and the answer was lost. Never twice for the same version, and never for zero coins.
     */
    fun announce(paid: Boolean, alreadyPaid: Boolean, coins: Int, shownForThisVersion: Boolean): Boolean =
        coins > 0 && (paid || (alreadyPaid && !shownForThisVersion))
}

class ProfileMarks {
    private var admin: Boolean? = null
    private var verified: Boolean? = null

    val isAdmin: Boolean get() = admin == true
    val isVerified: Boolean get() = verified == true

    fun read(admin: Boolean?, verified: Boolean?) {
        if (admin != null) this.admin = admin
        if (verified != null) this.verified = verified
    }

    fun reset() { admin = null; verified = null }
}

/**
 * The read the app makes when it opens on a session that was already on the phone. It tries a few
 * times before giving up: the panel and the badge used to be lost for the whole visit because the
 * one silent attempt at that moment failed, and signing out and in again was the only cure.
 */
object ProfileBoot {
    const val ATTEMPTS = 3
    private val SESSION_KEYS = setOf("not_authenticated", "JWT expired", "invalid_token", "PGRST301", "http_401")

    /** A 401 or a "no session" answer is final; anything else is worth another try. */
    fun failureFor(code: Int, key: String): ProfileFailure =
        if (code == 401 || key in SESSION_KEYS) ProfileFailure.Session else ProfileFailure.Network
    private val WAITS_MS = listOf(1_500L, 4_500L)

    suspend fun <T : Any> firstAnswer(
        attempts: Int = ATTEMPTS,
        waitsMs: List<Long> = WAITS_MS,
        wait: suspend (Long) -> Unit = { delay(it) },
        read: suspend () -> T?
    ): T? {
        for (i in 0 until attempts) {
            val answer = read()
            if (answer != null) return answer
            if (i < attempts - 1) wait(waitsMs.getOrElse(i) { waitsMs.lastOrNull() ?: 0L })
        }
        return null
    }
}
