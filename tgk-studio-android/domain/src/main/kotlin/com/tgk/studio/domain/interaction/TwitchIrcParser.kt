package com.tgk.studio.domain.interaction

import java.time.Instant

/** Parses Twitch chat IRC lines (read-only, anonymous connection) into [UnifiedChatMessage]s. */
object TwitchIrcParser {
    private const val ACTION_PREFIX = "\u0001ACTION "

    fun isPing(line: String) = line.startsWith("PING")

    /** Returns null for anything that is not a normal chat message (JOIN, NOTICE, PING, ...). */
    fun parsePrivmsg(rawLine: String, nowMs: Long): UnifiedChatMessage? {
        var line = rawLine.trim()
        if (line.isEmpty()) return null
        val tags = HashMap<String, String>()
        if (line.startsWith("@")) {
            val space = line.indexOf(' ')
            if (space < 0) return null
            line.substring(1, space).split(';').forEach { kv ->
                val eq = kv.indexOf('=')
                if (eq > 0) tags[kv.substring(0, eq)] = kv.substring(eq + 1)
            }
            line = line.substring(space + 1).trimStart()
        }
        if (!line.startsWith(":")) return null
        val bang = line.indexOf('!')
        val firstSpace = line.indexOf(' ')
        if (bang < 0 || firstSpace < 0 || bang > firstSpace) return null
        val nick = line.substring(1, bang)
        val rest = line.substring(firstSpace + 1)
        if (!rest.startsWith("PRIVMSG ")) return null
        val afterCmd = rest.removePrefix("PRIVMSG ")
        val textStart = afterCmd.indexOf(" :")
        if (textStart < 0) return null
        val channel = afterCmd.substring(0, textStart).trim().removePrefix("#")
        var text = afterCmd.substring(textStart + 2)
        if (text.startsWith(ACTION_PREFIX)) text = text.removePrefix(ACTION_PREFIX).removeSuffix("\u0001")
        if (text.isBlank()) return null

        val ts = tags["tmi-sent-ts"]?.toLongOrNull() ?: nowMs
        val badges = tags["badges"].orEmpty()
        val display = tags["display-name"]?.takeIf { it.isNotBlank() } ?: nick
        return UnifiedChatMessage(
            id = tags["id"]?.takeIf { it.isNotBlank() } ?: "tw-$ts-$nick",
            platform = ChatPlatformSource.TWITCH,
            platformAccountId = channel,
            authorName = display,
            authorChannelOrUserId = tags["user-id"]?.takeIf { it.isNotBlank() } ?: nick,
            text = text,
            publishedAtIso = Instant.ofEpochMilli(ts).toString(),
            publishedAtEpochMs = ts,
            isModerator = tags["mod"] == "1" || badges.contains("moderator/") || badges.contains("broadcaster/"),
            isMemberOrSupporter = tags["subscriber"] == "1" || badges.contains("subscriber/"),
            isOwner = badges.contains("broadcaster/"),
            sourceChannelName = "#$channel",
        )
    }
}
