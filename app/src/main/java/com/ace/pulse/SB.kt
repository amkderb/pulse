package com.ace.pulse

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

object SB {
    const val BASE = "https://wwomsattpwhyddvweutj.supabase.co"
    const val ANON = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Ind3b21zYXR0cHdoeWRkdndldXRqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTcyNzMzNTQsImV4cCI6MjExMjg0OTM1NH0.mueDye9X5kfTfr4zJKzukoFoJgzoJZ2NBXBa6E8AATQ"
    const val BUCKET = "pulse-media"
    const val PALLY_NUMBER = "12132856642"
    const val RT_URL = "wss://wwomsattpwhyddvweutj.supabase.co/realtime/v1/websocket"

    lateinit var appCtx: Context
    lateinit var prefs: SharedPreferences

    @Volatile var token: String? = null
    @Volatile var refresh: String? = null
    @Volatile var uid: String? = null
    @Volatile var username: String = ""
    @Volatile var displayName: String = ""

    val loggedIn: Boolean get() = token != null && uid != null

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    val mediaHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            if (req.url.host.endsWith("supabase.co")) {
                chain.proceed(
                    req.newBuilder()
                        .header("apikey", ANON)
                        .header("Authorization", "Bearer " + (token ?: ANON))
                        .build()
                )
            } else chain.proceed(req)
        }
        .build()

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        prefs = appCtx.getSharedPreferences("pulse", Context.MODE_PRIVATE)
        token = prefs.getString("token", null)
        refresh = prefs.getString("refresh", null)
        uid = prefs.getString("uid", null)
        username = prefs.getString("username", "") ?: ""
        displayName = prefs.getString("display", "") ?: ""
    }

    fun saveSession(tok: String, ref: String?, id: String, un: String, dn: String) {
        token = tok
        if (ref != null) refresh = ref
        uid = id
        username = un
        displayName = dn
        prefs.edit().putString("token", tok).putString("refresh", refresh).putString("uid", id).putString("username", un).putString("display", dn).apply()
    }

    fun clearSession() {
        token = null
        refresh = null
        uid = null
        username = ""
        displayName = ""
        prefs.edit().remove("token").remove("refresh").remove("uid").remove("username").remove("display").apply()
    }

    private fun parseError(code: Int, body: String): String {
        val o = jo(body)
        val m = o?.s("message")?.takeIf { it.isNotBlank() }
            ?: o?.s("error_description")?.takeIf { it.isNotBlank() }
            ?: o?.s("msg")?.takeIf { it.isNotBlank() }
            ?: o?.s("error")?.takeIf { it.isNotBlank() }
        if (m != null) return cleanError(m)
        return if (body.isNotBlank() && body.length < 160) body else "Request failed ($code)"
    }

    private fun cleanError(m: String): String {
        return when {
            m.contains("Invalid login credentials", true) -> "Wrong username or password"
            m.contains("already registered", true) -> "That username is taken"
            m.contains("duplicate key", true) -> "That username is taken"
            else -> m
        }
    }

    fun call(
        method: String,
        path: String,
        body: String? = null,
        auth: Boolean = true,
        raw: ByteArray? = null,
        contentType: String = "application/json",
        extra: Map<String, String> = emptyMap(),
        retry: Boolean = true
    ): String {
        val url = if (path.startsWith("http")) path else BASE + path
        val rb = Request.Builder().url(url).header("apikey", ANON)
        if (auth) rb.header("Authorization", "Bearer " + (token ?: ANON))
        if (auth) rb.header("Prefer", "return=representation")
        for ((k, v) in extra) rb.header(k, v)
        val reqBody: okhttp3.RequestBody? = when {
            raw != null -> raw.toRequestBody(contentType.toMediaType())
            body != null -> body.toRequestBody("application/json".toMediaType())
            method == "POST" || method == "PATCH" || method == "PUT" -> "{}".toRequestBody("application/json".toMediaType())
            else -> null
        }
        rb.method(method, reqBody)
        try {
            http.newCall(rb.build()).execute().use { r ->
                val text = r.body?.string() ?: ""
                if (r.code == 401 && auth && retry && refresh != null) {
                    if (tryRefresh()) return call(method, path, body, auth, raw, contentType, extra, false)
                }
                if (!r.isSuccessful) throw ApiException(r.code, parseError(r.code, text))
                return text
            }
        } catch (e: IOException) {
            throw ApiException(0, "No connection, check your internet")
        }
    }

    private fun tryRefresh(): Boolean {
        val ref = refresh ?: return false
        return try {
            val res = call("POST", "/auth/v1/token?grant_type=refresh_token", obj("refresh_token" to ref).toString(), auth = false, retry = false)
            val o = JSONObject(res)
            val tok = o.s("access_token")
            if (tok.isBlank()) return false
            val u = o.optJSONObject("user")
            val id = u?.s("id") ?: uid ?: return false
            saveSession(tok, o.s("refresh_token").ifBlank { ref }, id, username, displayName)
            true
        } catch (_: Exception) {
            false
        }
    }

    // ---------- auth ----------
    fun login(un: String, pw: String) {
        val u = un.lowercase().trim()
        val res = call("POST", "/auth/v1/token?grant_type=password", obj("email" to (u + "@pulse.app"), "password" to pw).toString(), auth = false)
        val o = JSONObject(res)
        val tok = o.s("access_token")
        val r = o.s("refresh_token")
        val user = o.optJSONObject("user") ?: JSONObject()
        val meta = user.optJSONObject("user_metadata") ?: JSONObject()
        val dn = meta.s("display_name").ifBlank { u }
        saveSession(tok, r, user.s("id"), u, dn)
    }

    fun signup(un: String, pw: String, dn: String) {
        val u = un.lowercase().trim()
        val d = dn.trim().ifBlank { u }
        call("POST", "/rest/v1/rpc/pulse_signup", obj("p_username" to u, "p_password" to pw, "p_display_name" to d).toString(), auth = false)
        login(u, pw)
    }

    fun changePassword(pw: String) {
        call("PUT", "/auth/v1/user", obj("password" to pw).toString())
    }

    // ---------- profile ----------
    fun loadProfile(): MeProfile? {
        val arr = ja(call("GET", "/rest/v1/pulse_profiles?id=eq.$uid&select=*"))
        val o = arr.optJSONObject(0) ?: return null
        return MeProfile(
            id = o.s("id"), username = o.s("username"), displayName = o.s("display_name"), bio = o.s("bio"),
            avatarPath = o.sn("avatar_path"), privacyLastSeen = o.optString("privacy_last_seen", "everyone"),
            privacyReceipts = o.optString("privacy_receipts", "everyone"), privacyAvatar = o.optString("privacy_avatar", "everyone"),
            notifications = o.b("notifications", true)
        )
    }

    fun updateProfile(fields: JSONObject) {
        call("PATCH", "/rest/v1/pulse_profiles?id=eq.$uid", fields.toString())
        if (fields.has("display_name")) displayName = fields.s("display_name")
    }

    // ---------- people and chats ----------
    fun searchUsers(q: String): List<User> {
        val arr = ja(call("POST", "/rest/v1/rpc/pulse_search_users", obj("q" to q).toString()))
        val out = mutableListOf<User>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseUser(it)) }
        return out
    }

    fun usersByIds(ids: List<String>): List<User> {
        if (ids.isEmpty()) return emptyList()
        val arrIds = JSONArray()
        ids.forEach { arrIds.put(it) }
        val arr = ja(call("POST", "/rest/v1/rpc/pulse_get_users", obj("p_ids" to arrIds).toString()))
        val out = mutableListOf<User>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseUser(it)) }
        return out
    }

    fun startDm(other: String): String = call("POST", "/rest/v1/rpc/pulse_start_dm", obj("p_other" to other).toString()).trim().trim('"')

    fun createGroup(name: String, ids: List<String>): String {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        return call("POST", "/rest/v1/rpc/pulse_create_group", obj("p_name" to name, "p_members" to arr).toString()).trim().trim('"')
    }

    fun groupCode(chatId: String, rotate: Boolean = false): String =
        call("POST", "/rest/v1/rpc/pulse_group_code", obj("p_chat" to chatId, "p_rotate" to rotate).toString()).trim().trim('"')

    fun joinGroup(code: String): String =
        call("POST", "/rest/v1/rpc/pulse_join_group", obj("p_code" to code.trim()).toString()).trim().trim('"')

    fun addMember(chatId: String, userId: String) {
        call("POST", "/rest/v1/rpc/pulse_add_member", obj("p_chat" to chatId, "p_user" to userId).toString())
    }

    fun removeMember(chatId: String, userId: String) {
        call("POST", "/rest/v1/rpc/pulse_remove_member", obj("p_chat" to chatId, "p_user" to userId).toString())
    }

    fun setRole(chatId: String, userId: String, role: String) {
        call("POST", "/rest/v1/rpc/pulse_set_role", obj("p_chat" to chatId, "p_user" to userId, "p_role" to role).toString())
    }

    fun chatList(): List<Chat> {
        val mem = ja(call("GET", "/rest/v1/pulse_chat_members?user_id=eq.$uid&select=chat_id,role"))
        val ids = mutableListOf<String>()
        for (i in 0 until mem.length()) {
            val cid = mem.optJSONObject(i)?.s("chat_id") ?: continue
            if (cid.isNotEmpty()) ids.add(cid)
        }
        if (ids.isEmpty()) return emptyList()
        val idList = ids.joinToString(",")
        val chatsArr = ja(call("GET", "/rest/v1/pulse_chats?id=in.($idList)&select=*"))
        val settingsArr = ja(call("GET", "/rest/v1/pulse_chat_settings?user_id=eq.$uid&select=*"))
        val settingsMap = HashMap<String, JSONObject>()
        for (i in 0 until settingsArr.length()) {
            val o = settingsArr.optJSONObject(i) ?: continue
            settingsMap[o.s("chat_id")] = o
        }
        val arrIds = JSONArray()
        ids.forEach { arrIds.put(it) }
        val p = obj("p_chats" to arrIds).toString()
        val membersArr = ja(call("POST", "/rest/v1/rpc/pulse_chat_members_view", p))
        val lastArr = ja(call("POST", "/rest/v1/rpc/pulse_last_messages", p))
        val unreadArr = ja(call("POST", "/rest/v1/rpc/pulse_unread", p))
        val membersMap = HashMap<String, MutableList<User>>()
        for (i in 0 until membersArr.length()) {
            val row = membersArr.optJSONObject(i) ?: continue
            val m = row.optJSONObject("member") ?: continue
            membersMap.getOrPut(row.s("chat_id")) { mutableListOf() }.add(parseUser(m))
        }
        val lastMap = HashMap<String, JSONObject>()
        for (i in 0 until lastArr.length()) {
            val row = lastArr.optJSONObject(i) ?: continue
            row.optJSONObject("msg")?.let { lastMap[row.s("chat_id")] = it }
        }
        val unreadMap = HashMap<String, Int>()
        for (i in 0 until unreadArr.length()) {
            val row = unreadArr.optJSONObject(i) ?: continue
            unreadMap[row.s("chat_id")] = row.i("unread")
        }
        val out = mutableListOf<Chat>()
        for (i in 0 until chatsArr.length()) {
            val o = chatsArr.optJSONObject(i) ?: continue
            val cid = o.s("id")
            val st = settingsMap[cid]
            val c = Chat(
                id = cid, kind = o.optString("kind", "dm"), name = o.s("name"), iconPath = o.sn("icon_path"),
                createdBy = o.s("created_by"), disappearingSeconds = o.i("disappearing_seconds"), description = o.s("description"),
                members = membersMap[cid] ?: emptyList(),
                lastMessage = lastMap[cid]?.let { parseLastMsg(it) },
                unread = unreadMap[cid] ?: 0
            )
            if (st != null) {
                c.pinned = st.b("pinned"); c.archived = st.b("archived"); c.muted = st.b("muted")
                c.locked = st.b("locked"); c.pinHash = st.sn("lock_pin"); c.wallpaper = st.optString("wallpaper", "ink")
                c.lastReadAt = st.sn("last_read_at"); c.clearedBefore = st.sn("cleared_before"); c.pinnedMessageId = st.sn("pinned_message_id")
            }
            out.add(c)
        }
        out.sortWith(compareByDescending<Chat> { it.pinned }.thenByDescending { parseTs(it.lastMessage?.createdAt) })
        return out
    }

    fun patchSettings(chatId: String, fields: JSONObject) {
        call("PATCH", "/rest/v1/pulse_chat_settings?chat_id=eq.$chatId&user_id=eq.$uid", fields.toString())
    }

    fun patchChat(chatId: String, fields: JSONObject) {
        call("PATCH", "/rest/v1/pulse_chats?id=eq.$chatId", fields.toString())
    }

    fun markRead(chatId: String) {
        call("POST", "/rest/v1/rpc/pulse_mark_read", obj("p_chat" to chatId).toString())
    }

    fun markDelivered(chatId: String) {
        call("POST", "/rest/v1/rpc/pulse_mark_delivered", obj("p_chat" to chatId).toString())
    }

    fun block(userId: String) {
        call("POST", "/rest/v1/rpc/pulse_block", obj("p_user" to userId).toString())
    }

    fun unblock(userId: String) {
        call("POST", "/rest/v1/rpc/pulse_unblock", obj("p_user" to userId).toString())
    }

    fun report(userId: String, reason: String) {
        call("POST", "/rest/v1/pulse_reports", obj("reporter_id" to uid, "reported_id" to userId, "reason" to reason).toString())
    }

    fun touch() {
        try {
            call("POST", "/rest/v1/rpc/pulse_touch", "{}")
        } catch (_: Exception) {
        }
    }

    // ---------- messages ----------
    private fun attachPolls(list: MutableList<Message>, chatId: String? = null, ids: List<String>? = null) {
        if (list.isEmpty()) return
        val pollArr = try {
            if (chatId != null) ja(call("GET", "/rest/v1/pulse_polls?chat_id=eq.$chatId&select=*,pulse_poll_votes(*)"))
            else ja(call("GET", "/rest/v1/pulse_polls?message_id=in.(${ids!!.joinToString(",")})&select=*,pulse_poll_votes(*)"))
        } catch (_: Exception) {
            return
        }
        val map = HashMap<String, Poll>()
        for (i in 0 until pollArr.length()) {
            val po = pollArr.optJSONObject(i) ?: continue
            val opts = mutableListOf<String>()
            val oa = po.optJSONArray("options")
            if (oa != null) for (k in 0 until oa.length()) opts.add(oa.optString(k, ""))
            val votes = mutableListOf<PollVote>()
            val va = po.optJSONArray("pulse_poll_votes")
            if (va != null) for (k in 0 until va.length()) {
                va.optJSONObject(k)?.let { v -> votes.add(PollVote(po.s("message_id"), v.s("user_id"), v.i("option_idx"))) }
            }
            map[po.s("message_id")] = Poll(po.s("message_id"), po.s("question"), opts, votes)
        }
        for (m in list) {
            val pl = map[m.id]
            if (pl != null) m.poll = pl
        }
    }

    fun searchMessages(q: String): List<Message> {
        val enc = java.net.URLEncoder.encode(q, "UTF-8").replace("+", "%20")
        val arr = ja(call("GET", "/rest/v1/pulse_messages?select=*,pulse_message_reactions(*)&deleted_for_all=eq.false&body=ilike.*$enc*&order=created_at.desc&limit=40"))
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it)) }
        return out
    }

    fun loadMessages(chatId: String): List<Message> {
        val arr = ja(call("GET", "/rest/v1/pulse_messages?chat_id=eq.$chatId&order=created_at.asc&limit=150&select=*,pulse_message_reactions(*)"))
        val starArr = ja(call("GET", "/rest/v1/pulse_message_stars?user_id=eq.$uid&select=message_id"))
        val stars = HashSet<String>()
        for (i in 0 until starArr.length()) {
            starArr.optJSONObject(i)?.s("message_id")?.let { if (it.isNotEmpty()) stars.add(it) }
        }
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it, stars)) }
        if (out.any { it.kind == "poll" }) attachPolls(out, chatId = chatId)
        return out
    }

    fun sendPoll(chatId: String, question: String, options: List<String>): Message {
        val m = sendMessage(chatId, "poll", question, clientTag = UUID.randomUUID().toString())
        val arr = JSONArray()
        options.forEach { arr.put(it) }
        call("POST", "/rest/v1/pulse_polls", obj("message_id" to m.id, "chat_id" to chatId, "question" to question, "options" to arr).toString())
        return m
    }

    fun votePoll(pollId: String, optionIdx: Int) {
        call("POST", "/rest/v1/pulse_poll_votes", obj("poll_id" to pollId, "user_id" to uid, "option_idx" to optionIdx).toString(), extra = mapOf("Prefer" to "resolution=merge-duplicates,return=representation"))
    }

    fun uploadGroupIcon(chatId: String, bytes: ByteArray, mime: String): String {
        val path = "groups/$chatId/${System.currentTimeMillis()}.jpg"
        upload(path, bytes, mime)
        patchChat(chatId, obj("icon_path" to path))
        return path
    }

    fun starredMessages(): List<Message> {
        val starArr = ja(call("GET", "/rest/v1/pulse_message_stars?user_id=eq.$uid&select=message_id"))
        val ids = mutableListOf<String>()
        for (i in 0 until starArr.length()) starArr.optJSONObject(i)?.s("message_id")?.let { if (it.isNotEmpty()) ids.add(it) }
        if (ids.isEmpty()) return emptyList()
        val arr = ja(call("GET", "/rest/v1/pulse_messages?id=in.(${ids.joinToString(",")})&order=created_at.desc&limit=200&select=*,pulse_message_reactions(*)"))
        val starSet = ids.toSet()
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it, starSet)) }
        if (out.any { it.kind == "poll" }) attachPolls(out, ids = out.filter { it.kind == "poll" }.map { it.id })
        return out
    }

    fun blockedUsers(): List<User> {
        val arr = ja(call("GET", "/rest/v1/pulse_blocks?blocker_id=eq.$uid&select=blocked_id"))
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.s("blocked_id")?.let { if (it.isNotEmpty()) ids.add(it) }
        return usersByIds(ids)
    }

    fun deleteAccount() {
        call("POST", "/rest/v1/rpc/pulse_delete_account", "{}")
    }

    fun chatMedia(chatId: String): List<Message> {
        val arr = ja(call("GET", "/rest/v1/pulse_messages?chat_id=eq.$chatId&kind=in.(image,gif)&order=created_at.desc&limit=60&select=*"))
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it)) }
        return out
    }

    fun chatLinks(chatId: String): List<Message> {
        val arr = ja(call("GET", "/rest/v1/pulse_messages?chat_id=eq.$chatId&deleted_for_all=eq.false&body=ilike.*http*&order=created_at.desc&limit=30&select=*"))
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it)) }
        return out
    }

    fun chatFiles(chatId: String): List<Message> {
        val arr = ja(call("GET", "/rest/v1/pulse_messages?chat_id=eq.$chatId&kind=in.(file,voice)&order=created_at.desc&limit=30&select=*"))
        val out = mutableListOf<Message>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseMessage(it)) }
        return out
    }

    fun sendMessage(
        chatId: String,
        kind: String,
        body: String,
        mediaPath: String? = null,
        mime: String? = null,
        fileName: String? = null,
        size: Long = 0,
        durMs: Int = 0,
        waveform: String? = null,
        replyTo: String? = null,
        forwarded: Boolean = false,
        clientTag: String? = null
    ): Message {
        val o = obj(
            "chat_id" to chatId, "sender_id" to uid, "kind" to kind, "body" to body,
            "media_path" to mediaPath, "media_mime" to mime, "media_name" to fileName,
            "media_size" to (if (size > 0) size else null), "media_duration_ms" to (if (durMs > 0) durMs else null),
            "media_waveform" to waveform, "reply_to" to replyTo, "forwarded" to forwarded, "client_tag" to clientTag
        )
        val res = call("POST", "/rest/v1/pulse_messages", o.toString())
        val arr = ja(res)
        val row = arr.optJSONObject(0) ?: throw ApiException(500, "Message not saved")
        return parseMessage(row)
    }

    fun restoreMessage(chatId: String, body: String, createdAt: String): Message {
        val o = obj(
            "chat_id" to chatId, "sender_id" to uid, "kind" to "text", "body" to body,
            "created_at" to createdAt, "client_tag" to UUID.randomUUID().toString()
        )
        val res = call("POST", "/rest/v1/pulse_messages", o.toString())
        val arr = ja(res)
        val row = arr.optJSONObject(0) ?: throw ApiException(500, "Message not restored")
        return parseMessage(row)
    }

    fun editMessage(id: String, body: String) {
        call("PATCH", "/rest/v1/pulse_messages?id=eq.$id", obj("body" to body, "edited_at" to nowIso()).toString())
    }

    fun deleteForAll(id: String) {
        call("PATCH", "/rest/v1/pulse_messages?id=eq.$id", obj("deleted_for_all" to true, "body" to "", "media_path" to null).toString())
    }

    fun deleteForMe(id: String) {
        call("POST", "/rest/v1/pulse_message_deletions", obj("message_id" to id, "user_id" to uid).toString())
    }

    fun setReaction(messageId: String, emoji: String, remove: Boolean) {
        if (remove) {
            call("DELETE", "/rest/v1/pulse_message_reactions?message_id=eq.$messageId&user_id=eq.$uid")
        } else {
            call("POST", "/rest/v1/pulse_message_reactions", obj("message_id" to messageId, "user_id" to uid, "emoji" to emoji).toString(), extra = mapOf("Prefer" to "resolution=merge-duplicates,return=representation"))
        }
    }

    fun toggleStar(messageId: String, on: Boolean) {
        if (on) call("POST", "/rest/v1/pulse_message_stars", obj("message_id" to messageId, "user_id" to uid).toString(), extra = mapOf("Prefer" to "resolution=merge-duplicates"))
        else call("DELETE", "/rest/v1/pulse_message_stars?message_id=eq.$messageId&user_id=eq.$uid")
    }

    // ---------- storage ----------
    fun upload(path: String, bytes: ByteArray, mime: String): String {
        call("POST", "$BASE/storage/v1/object/$BUCKET/$path", raw = bytes, contentType = mime, extra = mapOf("x-upsert" to "true"))
        return path
    }

    fun download(path: String): ByteArray {
        val req = Request.Builder().url(mediaUrl(path)).header("apikey", ANON).header("Authorization", "Bearer " + (token ?: ANON)).build()
        try {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw ApiException(r.code, "Download failed")
                return r.body?.bytes() ?: ByteArray(0)
            }
        } catch (e: IOException) {
            throw ApiException(0, "No connection, check your internet")
        }
    }

    fun mediaUrl(path: String): String = "$BASE/storage/v1/object/authenticated/$BUCKET/$path"

    fun uploadAvatar(bytes: ByteArray, mime: String): String {
        val path = "avatars/$uid/${System.currentTimeMillis()}.jpg"
        upload(path, bytes, mime)
        updateProfile(obj("avatar_path" to path))
        return path
    }

    // ---------- statuses ----------
    fun loadStatuses(): List<StatusItem> {
        val arr = ja(call("GET", "/rest/v1/pulse_statuses?expires_at=gt.${nowIso()}&order=created_at.desc&select=*"))
        val out = mutableListOf<StatusItem>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(parseStatus(it)) }
        return out
    }

    fun postStatus(kind: String, body: String, mediaPath: String?, bg: String) {
        call("POST", "/rest/v1/pulse_statuses", obj("user_id" to uid, "kind" to kind, "body" to body, "media_path" to mediaPath, "bg" to bg).toString())
    }

    fun deleteStatus(id: String) {
        call("DELETE", "/rest/v1/pulse_statuses?id=eq.$id")
    }

    fun viewStatus(id: String) {
        try {
            call("POST", "/rest/v1/pulse_status_views", obj("status_id" to id, "viewer_id" to uid).toString(), extra = mapOf("Prefer" to "resolution=ignore-duplicates"))
        } catch (_: Exception) {
        }
    }

    fun statusViewCounts(ids: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        if (ids.isEmpty()) return out
        val arr = ja(call("GET", "/rest/v1/pulse_status_views?status_id=in.(${ids.joinToString(",")})&select=status_id"))
        for (i in 0 until arr.length()) {
            val sid = arr.optJSONObject(i)?.s("status_id") ?: continue
            out[sid] = (out[sid] ?: 0) + 1
        }
        return out
    }
}
