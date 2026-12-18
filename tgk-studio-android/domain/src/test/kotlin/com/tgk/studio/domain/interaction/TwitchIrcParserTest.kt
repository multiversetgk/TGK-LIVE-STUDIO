package com.tgk.studio.domain.interaction

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TwitchIrcParserTest {
    private val line =
        "@badge-info=subscriber/8;badges=moderator/1,subscriber/6;display-name=Pammu;id=abc-123;mod=1;subscriber=1;" +
            "tmi-sent-ts=1700000000000;user-id=4242 :pammu!pammu@pammu.tmi.twitch.tv PRIVMSG #tgkchannel :hello world"

    @Test
    fun `parses a chat message with tags`() {
        val m = TwitchIrcParser.parsePrivmsg(line, nowMs = 5L)!!
        assertThat(m.platform).isEqualTo(ChatPlatformSource.TWITCH)
        assertThat(m.id).isEqualTo("abc-123")
        assertThat(m.authorName).isEqualTo("Pammu")
        assertThat(m.authorChannelOrUserId).isEqualTo("4242")
        assertThat(m.platformAccountId).isEqualTo("tgkchannel")
        assertThat(m.text).isEqualTo("hello world")
        assertThat(m.publishedAtEpochMs).isEqualTo(1_700_000_000_000L)
        assertThat(m.isModerator).isTrue()
        assertThat(m.isMemberOrSupporter).isTrue()
        assertThat(m.isOwner).isFalse()
    }

    @Test
    fun `parses a message without tags and strips ACTION`() {
        val m = TwitchIrcParser.parsePrivmsg(":bob!bob@bob.tmi.twitch.tv PRIVMSG #c :\u0001ACTION waves\u0001", nowMs = 77L)!!
        assertThat(m.authorName).isEqualTo("bob")
        assertThat(m.text).isEqualTo("waves")
        assertThat(m.publishedAtEpochMs).isEqualTo(77L)
    }

    @Test
    fun `ignores non chat lines`() {
        assertThat(TwitchIrcParser.parsePrivmsg(":tmi.twitch.tv 001 justinfan1 :Welcome, GLHF!", 0)).isNull()
        assertThat(TwitchIrcParser.parsePrivmsg(":x!x@x.tmi.twitch.tv JOIN #c", 0)).isNull()
        assertThat(TwitchIrcParser.parsePrivmsg("", 0)).isNull()
        assertThat(TwitchIrcParser.isPing("PING :tmi.twitch.tv")).isTrue()
    }
}
