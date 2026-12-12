package com.mozian.imposter.data

import com.mozian.imposter.ui.AdminLogRow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

private fun iso(s: String?): Long {
    if (s.isNullOrBlank()) return 0L
    return try {
        java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli()
    } catch (e: Exception) {
        try {
            val c = s.replace(Regex("\\.\\d+"), "")
            Instant.parse(if (c.endsWith("Z")) c else c + "Z").toEpochMilli()
        } catch (e2: Exception) { 0L }
    }
}

/** Epoch millis straight from the server's *_ms field, so no string parsing drifts. */
private fun ms(o: JSONObject?, key: String): Long {
    if (o == null) return 0L
    val v = o.optLong(key, 0L)
    return if (v > 0L) v else iso(o.optString(key.removeSuffix("_ms")))
}

/** JSON null and the empty string both mean "no value"; optString would hand back the text "null". */
fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun arr(o: JSONObject?, key: String): JSONArray = o?.optJSONArray(key) ?: JSONArray()

data class Player(
    val userId: String, val name: String, val avatar: String?, val score: Int,
    val isActive: Boolean, val isOwner: Boolean, val isMe: Boolean, val online: Boolean,
    val playerId: String? = null,
    /** The owner's verification mark, straight from the server. Never set on the phone. */
    val verified: Boolean = false
)

/** The owner asked for an early vote; the room opens it when a majority agrees. */
data class Consent(val userId: String, val yes: Boolean)

data class VoteRequest(val by: String?, val needed: Int, val yes: Int, val no: Int, val myConsent: Boolean?,
                       /** Every player who has answered, and how. */
                       val consents: List<Consent> = emptyList())

/** What the room decided about an early vote. It is shown for a few seconds and then gone. */
data class EarlyResult(val by: String?, val opened: Boolean, val yes: Int, val no: Int, val needed: Int,
                       val atMs: Long, val consents: List<Consent> = emptyList())

data class TurnEntry(val userId: String, val name: String, val avatar: String?)

data class Answer(val userId: String, val text: String)

data class Vote(val voterId: String, val targetId: String)

/** What one imposter wrote when the round was over, and whether it counted. */
data class Guess(val userId: String, val text: String, val correct: Boolean)

data class RoundResult(
    val imposterId: String, val word: String?, val category: String?,
    val caught: Boolean, val guess: String?, val guessCorrect: Boolean?,
    val votes: List<Vote>, val deltas: Map<String, Int>, val cancelled: Boolean, val reason: String,
    val imposterIds: List<String> = emptyList(), val guesses: List<Guess> = emptyList()
) {
    val imposters: List<String> get() = if (imposterIds.isNotEmpty()) imposterIds else listOf(imposterId)
    fun isImposter(userId: String): Boolean = imposters.contains(userId)
    fun guessOf(userId: String): Guess? = guesses.firstOrNull { it.userId == userId }
    fun voteOf(userId: String): Vote? = votes.firstOrNull { it.voterId == userId }
}

data class RoundState(
    val id: String, val number: Int, val phase: String,
    val phaseEndsAt: Long, val turnIndex: Int, val turnEndsAt: Long,
    val myRole: String, val currentTurnUserId: String?, val nextTurnUserId: String?,
    val turnOrder: List<TurnEntry>,
    val answers: List<Answer>, val myVote: String?, val votedCount: Int,
    val earlyCount: Int, val earlyNeeded: Int, val iRequestedEarly: Boolean,
    val voteRequest: VoteRequest? = null,
    val mySentThisTurn: Boolean = false,
    val earlyResult: EarlyResult? = null,
    val word: String?, val category: String?, val result: RoundResult?
) {
    val isImposter: Boolean get() = myRole == "imposter"
}

data class RoomInfo(
    val id: String, val code: String, val name: String, val mode: String, val roundSeconds: Int,
    val status: String, val ownerId: String, val isPublic: Boolean, val hasPassword: Boolean,
    val paused: Boolean, val pauseBy: String?,
    val imposterCount: Int = 1, val imposterLimit: Int = 1,
    /** The game clock: when this room's chosen time runs out. Null before a game starts. */
    val endsAtMs: Long? = null,
    /** What leaving this room costs him, from the one setting on the server. */
    val leavePenalty: Int = 20
)

data class Me(val userId: String, val isOwner: Boolean, val score: Int)

data class Phrase(val id: Long, val text: String)

data class ChatMessage(val userId: String, val name: String, val text: String, val at: Long,
                       /** A line the room itself wrote, like a player walking out. */
                       val system: Boolean = false)

data class RoomState(
    val serverNow: Long, val room: RoomInfo, val players: List<Player>, val me: Me,
    val round: RoundState?, val phrases: List<Phrase>, val messages: List<ChatMessage>
) {
    fun player(id: String?): Player? = players.firstOrNull { it.userId == id }
    fun nameOf(id: String?): String = player(id)?.name ?: "لاعب"
}

data class PublicRoom(
    val id: String, val code: String, val name: String, val mode: String, val status: String,
    val roundSeconds: Int, val hasPassword: Boolean, val players: Int, val owner: String,
    /** A room of his own that is not in the public list: reachable by code, shown to him only. */
    val hidden: Boolean = false
)

data class Friend(
    val id: String, val name: String, val avatar: String?, val canSend: Boolean, val lastSentAt: String?,
    val playerId: String? = null, val inRoom: Boolean = false,
    /** "on" (game open), "room" (sitting in a room) or "off", as the server sees it right now. */
    val state: String = "off",
    /** The owner's verification mark, straight from the server. */
    val verified: Boolean = false
)

/** A room I own that can still be invited into. */
data class MyRoom(val id: String, val code: String, val name: String, val players: Int, val maxPlayers: Int)

/** An invite waiting for me: who sent it and which room it is for. */
data class Invite(
    val id: Long, val fromName: String, val fromPlayerId: String?, val roomName: String,
    val roomCode: String, val players: Int, val maxPlayers: Int
)

data class PlayerHit(
    val id: String, val name: String, val avatar: String?, val isFriend: Boolean, val blocked: Boolean,
    val playerId: String? = null, val requested: Boolean = false, val wantsMe: Boolean = false,
    val admin: Boolean = false
)

data class FriendsData(
    val myName: String, val balance: Int, val sendAmount: Int, val dailyAmount: Int,
    val dailyAvailable: Boolean, val friends: List<Friend>, val blocked: List<Friend>,
    val myPlayerId: String? = null, val requests: List<Friend> = emptyList()
)

/** One broadcast: what it says, who sent it, and how many have seen it (admin view only). */
data class Announcement(
    val id: Long, val title: String?, val body: String, val createdAt: String = "",
    val by: String = "", val seen: Int = 0
)

object Parse {
    fun state(o: JSONObject): RoomState {
        val room = o.optJSONObject("room") ?: JSONObject()
        val me = o.optJSONObject("me") ?: JSONObject()
        val players = ArrayList<Player>()
        val pa = arr(o, "players")
        for (i in 0 until pa.length()) {
            val p = pa.optJSONObject(i) ?: continue
            players.add(Player(
                p.optString("user_id"), p.str("name") ?: "لاعب", p.str("avatar"),
                p.optInt("score"), p.optBoolean("is_active"), p.optBoolean("is_owner"),
                p.optBoolean("is_me"), p.optBoolean("online"), p.str("player_id"),
                p.optBoolean("verified")
            ))
        }
        val phrases = ArrayList<Phrase>()
        val ph = arr(o, "phrases")
        for (i in 0 until ph.length()) {
            val p = ph.optJSONObject(i) ?: continue
            phrases.add(Phrase(p.optLong("id"), p.optString("text")))
        }
        val messages = ArrayList<ChatMessage>()
        val ma = arr(o, "messages")
        for (i in 0 until ma.length()) {
            val m = ma.optJSONObject(i) ?: continue
            messages.add(ChatMessage(m.optString("user_id"), m.str("name") ?: "لاعب", m.optString("text"), iso(m.optString("at")), m.optBoolean("is_system")))
        }
        return RoomState(
            serverNow = ms(o, "server_now_ms"),
            room = RoomInfo(
                room.optString("id"), room.optString("code"), room.str("name") ?: "روم", room.optString("mode"),
                room.optInt("round_seconds"), room.optString("status"), room.optString("owner_id"),
                room.optBoolean("is_public"), room.optBoolean("has_password"),
                room.optBoolean("paused"), room.str("pause_by"),
                room.optInt("imposter_count", 1), room.optInt("imposter_limit", 1),
                room.optLong("ends_at_ms").takeIf { it > 0 },
                room.optInt("leave_penalty", 20)
            ),
            players = players,
            me = Me(me.optString("user_id"), me.optBoolean("is_owner"), me.optInt("score")),
            round = o.optJSONObject("round")?.let { round(it) },
            phrases = phrases,
            messages = messages
        )
    }

    private fun round(r: JSONObject): RoundState {
        val order = ArrayList<TurnEntry>()
        val oa = arr(r, "turn_order")
        for (i in 0 until oa.length()) {
            val t = oa.optJSONObject(i) ?: continue
            order.add(TurnEntry(t.optString("user_id"), t.str("name") ?: "لاعب", t.str("avatar")))
        }
        val answers = ArrayList<Answer>()
        val aa = arr(r, "answers")
        for (i in 0 until aa.length()) {
            val a = aa.optJSONObject(i) ?: continue
            answers.add(Answer(a.optString("user_id"), a.optString("text")))
        }
        val res = r.optJSONObject("result")
        return RoundState(
            id = r.optString("id"), number = r.optInt("number"), phase = r.optString("phase"),
            phaseEndsAt = ms(r, "phase_ends_at_ms"), turnIndex = r.optInt("turn_index"),
            turnEndsAt = ms(r, "turn_ends_at_ms"), myRole = r.optString("my_role"),
            currentTurnUserId = r.str("current_turn_user_id"),
            nextTurnUserId = r.str("next_turn_user_id"),
            turnOrder = order, answers = answers,
            myVote = r.str("my_vote"),
            mySentThisTurn = r.optBoolean("my_sent_this_turn", false),
            votedCount = r.optInt("voted_count"), earlyCount = r.optInt("early_count"),
            earlyNeeded = r.optInt("early_needed"), iRequestedEarly = r.optBoolean("i_requested_early"),
            voteRequest = r.optJSONObject("vote_request")?.let {
                VoteRequest(it.str("by"), it.optInt("needed", 1), it.optInt("yes", 0), it.optInt("no", 0),
                    if (it.has("my_consent") && !it.isNull("my_consent")) it.optBoolean("my_consent") else null,
                    (0 until (it.optJSONArray("consents")?.length() ?: 0)).map { i ->
                        val c = it.optJSONArray("consents")!!.optJSONObject(i)
                        Consent(c.optString("user_id"), c.optBoolean("yes"))
                    })
            },
            earlyResult = r.optJSONObject("early_result")?.let {
                EarlyResult(it.str("by"), it.optBoolean("opened"), it.optInt("yes", 0), it.optInt("no", 0),
                    it.optInt("needed", 1), it.optLong("at_ms"),
                    (0 until (it.optJSONArray("consents")?.length() ?: 0)).map { i ->
                        val c = it.optJSONArray("consents")!!.optJSONObject(i)
                        Consent(c.optString("user_id"), c.optBoolean("yes"))
                    })
            },
            word = r.str("word"),
            category = r.str("category"),
            result = res?.let { result(it) }
        )
    }

    private fun result(o: JSONObject): RoundResult {
        val votes = ArrayList<Vote>()
        val va = arr(o, "votes")
        for (i in 0 until va.length()) {
            val v = va.optJSONObject(i) ?: continue
            votes.add(Vote(v.optString("voter_id"), v.optString("target_id")))
        }
        val deltas = HashMap<String, Int>()
        val da = arr(o, "deltas")
        for (i in 0 until da.length()) {
            val d = da.optJSONObject(i) ?: continue
            deltas[d.optString("user_id")] = d.optInt("delta")
        }
        val imposterIds = ArrayList<String>()
        val ia = arr(o, "imposter_ids")
        for (i in 0 until ia.length()) imposterIds.add(ia.optString(i))
        val guesses = ArrayList<Guess>()
        val ga = arr(o, "guesses")
        for (i in 0 until ga.length()) {
            val g = ga.optJSONObject(i) ?: continue
            guesses.add(Guess(g.optString("user_id"), g.optString("text"), g.optBoolean("correct")))
        }
        return RoundResult(
            imposterId = o.optString("imposter_id"), word = o.optString("word").ifBlank { null },
            category = o.optString("category").ifBlank { null }, caught = o.optBoolean("caught"),
            guess = o.optString("guess").ifBlank { null },
            guessCorrect = if (o.has("guess_correct") && !o.isNull("guess_correct")) o.optBoolean("guess_correct") else null,
            votes = votes, deltas = deltas, cancelled = o.optBoolean("cancelled"), reason = o.optString("reason"),
            imposterIds = imposterIds, guesses = guesses
        )
    }

    fun friends(o: JSONObject): FriendsData {
        val me = o.optJSONObject("me") ?: JSONObject()
        fun list(key: String): List<Friend> {
            val out = ArrayList<Friend>()
            val a = arr(o, key)
            for (i in 0 until a.length()) {
                val f = a.optJSONObject(i) ?: continue
                out.add(Friend(f.optString("id"), f.str("name") ?: "لاعب", f.str("avatar"),
                    f.optBoolean("can_send"), f.str("last_sent_at"), f.str("player_id"),
                    f.optBoolean("in_room"),
                    f.str("state") ?: if (f.optBoolean("in_room")) "room" else "off",
                    f.optBoolean("verified")))
            }
            return out
        }
        return FriendsData(
            myName = me.str("name") ?: "", balance = me.optInt("balance", 0),
            sendAmount = o.optInt("send_amount", 20), dailyAmount = o.optInt("daily_amount", 100),
            dailyAvailable = o.optBoolean("daily_available", false),
            friends = list("friends"), blocked = list("blocked"), requests = list("requests"),
            myPlayerId = me.str("player_id")
        )
    }

    fun myRooms(a: JSONArray): List<MyRoom> {
        val out = ArrayList<MyRoom>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(MyRoom(o.optString("room_id"), o.optString("code"), o.str("name") ?: "روم",
                o.optInt("players"), o.optInt("max_players", 3)))
        }
        return out
    }

    fun invites(a: JSONArray): List<Invite> {
        val out = ArrayList<Invite>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(Invite(o.optLong("id"), o.str("from_name") ?: "صاحبك", o.str("from_player_id"),
                o.str("room_name") ?: "روم", o.optString("room_code"), o.optInt("players"), o.optInt("max_players", 3)))
        }
        return out
    }

    fun playerHits(a: JSONArray): List<PlayerHit> {
        val out = ArrayList<PlayerHit>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(PlayerHit(o.optString("id"), o.str("name") ?: "لاعب", o.str("avatar"),
                o.optBoolean("is_friend"), o.optBoolean("blocked"), o.str("player_id"),
                o.optBoolean("requested"), o.optBoolean("wants_me"), o.optBoolean("admin")))
        }
        return out
    }

    fun publicRooms(a: JSONArray): List<PublicRoom> {
        val out = ArrayList<PublicRoom>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out.add(PublicRoom(o.optString("id"), o.optString("code"), o.optString("name"), o.optString("mode"),
                o.optString("status"), o.optInt("round_seconds"), o.optBoolean("has_password"),
                o.optInt("players"), o.optString("owner"),
                hidden = o.optBoolean("mine") && !o.optBoolean("is_public", true)))
        }
        return out
    }

    fun announcement(o: JSONObject) = Announcement(
        id = o.optLong("id"), title = o.str("title"), body = o.optString("body"),
        createdAt = o.optString("created_at"), by = o.str("by") ?: "", seen = o.optInt("seen")
    )

    fun announcements(a: JSONArray): List<Announcement> =
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { o -> announcement(o) } }

    fun adminLog(a: JSONArray): List<AdminLogRow> =
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o ->
                AdminLogRow(
                    id = o.optLong("id"), action = o.optString("action"),
                    admin = o.str("admin") ?: "—", target = o.str("target") ?: "—",
                    amount = if (o.isNull("amount")) null else o.optInt("amount"),
                    reason = o.str("reason"), at = o.optString("created_at")
                )
            }
        }
}
