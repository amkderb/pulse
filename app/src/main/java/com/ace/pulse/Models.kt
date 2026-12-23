package com.ace.pulse

import org.json.JSONArray
import org.json.JSONObject

fun jo(s: String?): JSONObject? = try {
    if (s.isNullOrBlank()) null else JSONObject(s)
} catch (_: Exception) {
    null
}

fun ja(s: String?): JSONArray = try {
    if (s.isNullOrBlank()) JSONArray() else JSONArray(s)
} catch (_: Exception) {
    JSONArray()
}

fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
fun JSONObject.sn(k: String): String? = if (isNull(k)) null else optString(k, null)?.takeIf { it.isNotEmpty() }
fun JSONObject.b(k: String, d: Boolean = false): Boolean = optBoolean(k, d)
fun JSONObject.i(k: String, d: Int = 0): Int = optInt(k, d)

fun obj(vararg pairs: Pair<String, Any?>): JSONObject {
    val o = JSONObject()
    for ((k, v) in pairs) {
        when (v) {
            null -> o.put(k, JSONObject.NULL)
            is Boolean -> o.put(k, v)
            is Int -> o.put(k, v)
            is Long -> o.put(k, v)
            is String -> o.put(k, v)
            is JSONObject -> o.put(k, v)
            is JSONArray -> o.put(k, v)
            else -> o.put(k, v.toString())
        }
    }
    return o
}

data class User(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String = "",
    val avatarPath: String? = null,
    val lastSeen: String? = null,
    val role: String = "member",
    val lastReceiptAt: String? = null,
    val lastDeliveredAt: String? = null,
    val privacyReceipts: String = "everyone",
    val isContact: Boolean = false,
    val blockedByMe: Boolean = false
) {
    fun name(): String = displayName.ifBlank { username }
    fun initial(): String = name().take(1).uppercase()
}

fun parseUser(o: JSONObject): User = User(
    id = o.s("id"),
    username = o.s("username"),
    displayName = o.s("display_name"),
    bio = o.s("bio"),
    avatarPath = o.sn("avatar_path"),
    lastSeen = o.sn("last_seen"),
    role = o.optString("role", "member"),
    lastReceiptAt = o.sn("last_receipt_at"),
    lastDeliveredAt = o.sn("last_delivered_at"),
    privacyReceipts = o.optString("privacy_receipts", "everyone"),
    isContact = o.b("is_contact"),
    blockedByMe = o.b("blocked_by_me")
)

data class LastMsg(
    val id: String,
    val senderId: String,
    val kind: String,
    val body: String,
    val createdAt: String,
    val deletedForAll: Boolean,
    val mediaName: String? = null
)

fun parseLastMsg(o: JSONObject): LastMsg = LastMsg(
    id = o.s("id"), senderId = o.s("sender_id"), kind = o.optString("kind", "text"), body = o.s("body"),
    createdAt = o.s("created_at"), deletedForAll = o.b("deleted_for_all"), mediaName = o.sn("media_name")
)

data class Chat(
    val id: String,
    val kind: String,
    var name: String,
    val iconPath: String? = null,
    val createdBy: String = "",
    val disappearingSeconds: Int = 0,
    var pinned: Boolean = false,
    var archived: Boolean = false,
    var muted: Boolean = false,
    var locked: Boolean = false,
    var pinHash: String? = null,
    var wallpaper: String = "ink",
    var lastReadAt: String? = null,
    var clearedBefore: String? = null,
    var pinnedMessageId: String? = null,
    var description: String = "",
    var members: List<User> = emptyList(),
    var lastMessage: LastMsg? = null,
    var unread: Int = 0
) {
    fun title(myId: String?): String {
        val nick = Store.nicknames[id]
        if (!nick.isNullOrBlank()) return nick
        if (kind == "group") return name.ifBlank { "Group" }
        val other = members.firstOrNull { it.id != myId }
        return other?.name() ?: name.ifBlank { "Chat" }
    }
    fun other(myId: String?): User? = members.firstOrNull { it.id != myId }
    fun isAdmin(myId: String?): Boolean = members.any { it.id == myId && it.role == "admin" }
}

data class Reaction(val messageId: String, val userId: String, val emoji: String)

data class Message(
    val id: String,
    val chatId: String,
    val senderId: String,
    var kind: String,
    var body: String,
    var mediaPath: String? = null,
    var mediaMime: String? = null,
    var mediaName: String? = null,
    var mediaSize: Long = 0,
    var mediaDurationMs: Int = 0,
    var mediaWaveform: String? = null,
    var replyTo: String? = null,
    var forwarded: Boolean = false,
    var starred: Boolean = false,
    var editedAt: String? = null,
    var deletedForAll: Boolean = false,
    val createdAt: String,
    var expiresAt: String? = null,
    var clientTag: String? = null,
    var reactions: List<Reaction> = emptyList(),
    var poll: Poll? = null
)

data class PollVote(val pollId: String, val userId: String, val optionIdx: Int)

data class Poll(
    val messageId: String,
    val question: String,
    val options: List<String>,
    val votes: List<PollVote> = emptyList()
)

fun parseMessage(o: JSONObject, starIds: Set<String> = emptySet()): Message {
    val id = o.s("id")
    val rl = mutableListOf<Reaction>()
    val ra = o.optJSONArray("pulse_message_reactions")
    if (ra != null) {
        for (i in 0 until ra.length()) {
            val r = ra.optJSONObject(i) ?: continue
            rl.add(Reaction(id, r.s("user_id"), r.s("emoji")))
        }
    }
    return Message(
        id = id, chatId = o.s("chat_id"), senderId = o.s("sender_id"), kind = o.optString("kind", "text"), body = o.s("body"),
        mediaPath = o.sn("media_path"), mediaMime = o.sn("media_mime"), mediaName = o.sn("media_name"),
        mediaSize = o.optLong("media_size", 0), mediaDurationMs = o.optInt("media_duration_ms", 0), mediaWaveform = o.sn("media_waveform"),
        replyTo = o.sn("reply_to"), forwarded = o.b("forwarded"), starred = starIds.contains(id) || o.b("starred"),
        editedAt = o.sn("edited_at"), deletedForAll = o.b("deleted_for_all"), createdAt = o.s("created_at"), expiresAt = o.sn("expires_at"),
        clientTag = o.sn("client_tag"), reactions = rl
    )
}

data class StatusItem(
    val id: String,
    val userId: String,
    val kind: String,
    val body: String,
    val mediaPath: String?,
    val bg: String,
    val createdAt: String,
    val expiresAt: String
)

fun parseStatus(o: JSONObject): StatusItem = StatusItem(
    id = o.s("id"), userId = o.s("user_id"), kind = o.optString("kind", "text"), body = o.s("body"),
    mediaPath = o.sn("media_path"), bg = o.optString("bg", "emerald"), createdAt = o.s("created_at"), expiresAt = o.s("expires_at")
)

data class MeProfile(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarPath: String?,
    val privacyLastSeen: String,
    val privacyReceipts: String,
    val privacyAvatar: String,
    val notifications: Boolean
)

data class TypingInfo(val name: String, val at: Long)

data class SendResult(val ok: Boolean, val message: Message?, val error: String?)
