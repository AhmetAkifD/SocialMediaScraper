package com.socialmediascraper.scraper

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TwitterParserTest {

    @Test
    fun decodesJsStringEscapes() {
        val src = """x"a\"b\\c\ndç\x41\u{1F600}"rest"""
        val (decoded, end) = TwitterParser.decodeJsString(src, 2)!!
        assertEquals("a\"b\\c\ndçA😀", decoded)
        assertEquals("rest", src.substring(end))
    }

    @Test
    fun parsesEmbeddedGraphQlTimeline() {
        val tweet = """{"__typename":"Tweet","rest_id":"2111336450058817751",""" +
            """"core":{"user_results":{"result":{"__typename":"User","avatar":{"image_url":"https://pbs.twimg.com/a_normal.jpg"},"core":{"name":"Örnek","screen_name":"Ornek"}}}},""" +
            """"counts":{"favorite_count":5,"retweet_count":2,"reply_count":1},""" +
            """"details":{"created_at_ms":1792216811000,"full_text":"Merhaba &amp; dünya https://t.co/abc https://t.co/media"},""" +
            """"url_entities":[{"url":"https://t.co/abc","expanded_url":"https://example.com/x","display_url":"example.com/x"}],""" +
            """"media_entities2":[{"type":"photo","media_url_https":"https://pbs.twimg.com/media/X.jpg","original_info":{"width":1200,"height":900}}],""" +
            """"views":{"count":"42"}}"""
        val json = """{"data":{"user_result_by_screen_name":{"result":{"__typename":"User","profile_user_originals_timeline":{"timeline":{"instructions":[""" +
            """{"__typename":"TimelineAddEntries","entries":[{"content":{"content":{"tweet_results":{"result":$tweet}}}}]}]}}}}}}"""
        val profileJson = """{"data":{"user_result_by_screen_name":{"result":{"__typename":"User","core":{"name":"Örnek","screen_name":"Ornek"},"avatar":{"image_url":"https://pbs.twimg.com/a_normal.jpg"}}}}}"""
        val html = "<script>(\$R=>\$R[1]={kind:\"Result.Ok\",value:\"${jsEscape(profileJson)}\"},\$R[2]={kind:\"Result.Ok\",value:\"${jsEscape(json)}\"})</script>"

        val page = TwitterParser.parse(html, "Ornek")
        assertEquals("Ornek", page.profile?.handle)
        assertEquals("https://pbs.twimg.com/a_bigger.jpg", page.profile?.avatarUrl)
        assertEquals(1, page.posts.size)
        val post = page.posts.single()
        assertEquals("2111336450058817751", post.id)
        assertEquals("Merhaba & dünya https://example.com/x", post.text)
        assertEquals(1792216811000, post.createdAt)
        assertEquals(5, post.likeCount)
        assertEquals(42L, post.viewCount)
        assertEquals(1, post.media.size)
        assertEquals("https://x.com/Ornek/status/2111336450058817751", post.url)
    }

    private fun legacyTweet(id: String, handle: String, text: String, extra: String = "") =
        """{"__typename":"Tweet","rest_id":"$id","core":{"user_results":{"result":{"__typename":"User","legacy":{"screen_name":"$handle","name":"$handle"}}}},""" +
            """"legacy":{"full_text":"$text","created_at":"Wed Oct 16 10:00:00 +0000 2026","favorite_count":3$extra}}"""

    private fun entry(id: String, tweet: String) =
        """{"entryId":"$id","content":{"itemContent":{"tweet_results":{"result":$tweet}}}}"""

    @Test
    fun parsesLoggedInRepliesAndRetweets() {
        val reply = legacyTweet("3", "Ornek", "@baska evet", ""","in_reply_to_screen_name":"baska"""")
        val parent = legacyTweet("2", "baska", "soru?")
        val retweet = legacyTweet(
            "4", "Ornek", "RT @baska: soru?",
            ""","retweeted_status_result":{"result":$parent}""",
        )
        val ad = legacyTweet("5", "Reklam", "satın al")
        val json = JSONObject(
            """{"data":{"user":{"result":{"__typename":"User","timeline":{"timeline":{"instructions":[{"type":"TimelineAddEntries","entries":[""" +
                listOf(
                    """{"entryId":"profile-conversation-1","content":{"items":[""" +
                        """{"item":{"itemContent":{"tweet_results":{"result":$parent}}}},""" +
                        """{"item":{"itemContent":{"tweet_results":{"result":$reply}}}}]}}""",
                    entry("tweet-4", retweet),
                    entry("promoted-tweet-5", ad),
                ).joinToString(",") + "]}]}}}}}}",
        )

        val page = TwitterParser.parsePayloads(listOf(json), "Ornek", ownOnly = true)
        assertEquals(listOf("3", "4"), page.posts.map { it.id }.sorted())
        val r = page.posts.first { it.id == "3" }
        assertEquals("baska", r.replyTo)
        assertEquals("evet", r.text)
        val rt = page.posts.first { it.id == "4" }
        assertEquals("Ornek", rt.retweetedBy)
        assertEquals("baska", rt.authorHandle)
        assertEquals("soru?", rt.text)
        assertEquals("https://x.com/baska/status/2", rt.url)
    }

    @Test
    fun parsesConversationReplies() {
        fun tweet(id: String, handle: String, text: String, date: String, replyTo: String? = null, replyToId: String? = null) =
            """{"__typename":"Tweet","rest_id":"$id","core":{"user_results":{"result":{"__typename":"User","legacy":{"screen_name":"$handle","name":"$handle"}}}},""" +
                """"legacy":{"full_text":"$text","created_at":"$date","favorite_count":1""" +
                (replyTo?.let { ""","in_reply_to_screen_name":"$it","in_reply_to_status_id_str":"$replyToId"""" } ?: "") + "}}"
        val parent = tweet("1", "baska", "ilk", "Wed Oct 15 10:00:00 +0000 2026")
        val focal = tweet("2", "Ornek", "@baska gönderi", "Wed Oct 15 11:00:00 +0000 2026", "baska", "1")
        val reply = tweet("3", "okur", "@Ornek harika", "Wed Oct 15 12:00:00 +0000 2026", "Ornek", "2")
        val nested = tweet("4", "Ornek", "@okur teşekkürler", "Wed Oct 15 13:00:00 +0000 2026", "okur", "3")
        val related = tweet("9", "yabanci", "başka konu", "Wed Oct 15 14:00:00 +0000 2026")
        val json = JSONObject(
            """{"data":{"threaded_conversation_with_injections_v2":{"instructions":[{"type":"TimelineAddEntries","entries":[""" +
                entry("tweet-1", parent) + "," + entry("tweet-2", focal) + "," +
                """{"entryId":"conversationthread-3","content":{"items":[""" +
                """{"item":{"itemContent":{"tweet_results":{"result":$reply}}}},""" +
                """{"item":{"itemContent":{"tweet_results":{"result":$nested}}}}]}},""" +
                """{"entryId":"tweetdetailrelatedtweets-1","content":{"items":[{"item":{"itemContent":{"tweet_results":{"result":$related}}}}]}}""" +
                "]}]}}}",
        )

        val conversation = TwitterParser.parseConversation(listOf(json), "2")
        assertEquals("2", conversation.focal?.id)
        assertEquals(listOf("3", "4"), conversation.replies.map { it.id })
        assertEquals("harika", conversation.replies[0].text)
        assertEquals("okur", conversation.replies[0].authorHandle)
        assertEquals("3", conversation.replies[1].replyToId)
    }

    /** Aralık 2026 biçimi: entry_id, details.full_text ve reply_to_results / reply_to_user_results. */
    @Test
    fun parsesNewConversationFormat() {
        fun tweet(id: String, handle: String, text: String, ms: Long, replyToId: String? = null, replyToHandle: String? = null) =
            """{"__typename":"Tweet","rest_id":"$id","core":{"user_results":{"result":{"__typename":"User","core":{"name":"$handle","screen_name":"$handle"}}}},""" +
                """"details":{"created_at_ms":$ms,"full_text":"$text"},"legacy":{"lang":"tr"}""" +
                (replyToId?.let {
                    ""","reply_to_results":{"__typename":"TweetResults","rest_id":"$it"},""" +
                        """"reply_to_user_results":{"rest_id":"1","result":{"__typename":"User","core":{"screen_name":"$replyToHandle"}}}"""
                } ?: "") + "}"
        fun item(t: String) = """{"item":{"content":{"tweet_results":{"result":$t}}}}"""
        val focal = tweet("10", "Ornek", "gönderi", 1_000)
        val reply = tweet("11", "okur", "@Ornek güzel", 2_000, "10", "Ornek")
        val nested = tweet("12", "Ornek", "@okur sağol", 3_000, "11", "okur")
        val json = JSONObject(
            """{"data":{"threaded_conversation_with_injections_v2":{"instructions":[{"__typename":"TimelineAddEntries","entries":[""" +
                """{"entry_id":"tweet-10","content":{"content":{"tweet_results":{"result":$focal}}}},""" +
                """{"entry_id":"conversationthread-11","content":{"items":[${item(reply)},${item(nested)}]}},""" +
                """{"entry_id":"cursor-bottom-1","content":{"cursor_type":"Bottom","value":"x"}}""" +
                "]}]}}}",
        )
        val conversation = TwitterParser.parseConversation(listOf(json), "10")
        assertEquals("10", conversation.focal?.id)
        assertEquals(listOf("11", "12"), conversation.replies.map { it.id })
        assertEquals("güzel", conversation.replies[0].text)
        assertEquals("10", conversation.replies[0].replyToId)
        assertEquals("11", conversation.replies[1].replyToId)
        assertEquals("okur", conversation.replies[1].replyTo)
    }

    @Test
    fun detectsLayoutChange() {
        val noTimeline = JSONObject("""{"data":{"user_result_by_screen_name":{"result":{"__typename":"User","core":{"name":"A","screen_name":"A"}}}}}""")
        val page = TwitterParser.parsePayloads(listOf(noTimeline), "A", ownOnly = false)
        assertEquals(ScrapeErrors.LAYOUT_CHANGED, ScrapeErrors.check(page, "A")?.message)

        val unknownTweets = JSONObject(
            """{"data":{"user":{"result":{"timeline":{"instructions":[{"entries":[{"entryId":"tweet-1","content":{"yeniAlan":{}}}]}]}}}}}""",
        )
        val page2 = TwitterParser.parsePayloads(listOf(unknownTweets), "A", ownOnly = false)
        assertEquals(ScrapeErrors.LAYOUT_CHANGED, ScrapeErrors.check(page2, "A")?.message)
        assertTrue(!TwitterParser.hasEmbeddedData("<html>bambaşka bir sayfa</html>"))
    }

    /** Sonuç etiketi ne olursa olsun (eski "Result.Ok", yeni 0) gömülü JSON okunmalı. */
    @Test
    fun readsPayloadsRegardlessOfResultTag() {
        val json = jsEscape("""{"data":{"user_result_by_screen_name":{"result":{"__typename":"User","core":{"name":"A","screen_name":"a"}}}}}""")
        for (kind in listOf("\"Result.Ok\"", "0", "\"YeniEtiket\"")) {
            val html = "x={kind:$kind,value:\"$json\"},y={value:\"düz metin\"}"
            assertTrue(TwitterParser.hasEmbeddedData(html))
            assertEquals(kind, "a", TwitterParser.parse(html, "a").profile?.handle)
        }
    }

    @Test
    fun emptyPageHasNoData() {
        val page = TwitterParser.parse("<html>kind:\"Result.Ok\",value:\"{\\\"data\\\":{}}\"</html>", "yok")
        assertNull(page.profile)
        assertTrue(page.posts.isEmpty())
    }

    @Test
    fun normalizesHandles() {
        assertEquals("TwitterHesabi", TwitterScraper.normalizeHandle(" @TwitterHesabi "))
        assertEquals("abc_1", TwitterScraper.normalizeHandle("https://x.com/abc_1/status/1"))
        assertEquals("abc", TwitterScraper.normalizeHandle("twitter.com/abc"))
        assertNull(TwitterScraper.normalizeHandle("geçersiz hesap"))
        assertNull(TwitterScraper.normalizeHandle("@"))
    }

    /** `-PxHtmlDir=<klasör>` ile verilen, x.com'dan kaydedilmiş gerçek sayfaları ayrıştırır. */
    @Test
    fun parsesSavedRealPages() {
        val dir = System.getProperty("xHtmlDir").orEmpty()
        assumeTrue(dir.isNotEmpty())
        val files = File(dir).listFiles { f -> f.extension == "html" }.orEmpty()
        assumeTrue(files.isNotEmpty())
        for (file in files) {
            val page = TwitterParser.parse(file.readText(), file.nameWithoutExtension)
            println("${file.name}: profil=${page.profile} gönderi=${page.posts.size}")
            page.posts.forEach { println("  ${it.id} ${it.createdAt} pinned=${it.isPinned} media=${it.media.map { m -> m.type }} quoted=${it.quoted?.authorHandle} | ${it.text.take(70).replace('\n', ' ')}") }
            if (page.profile != null) assertTrue("${file.name} gönderi bulunamadı", page.posts.isNotEmpty())
        }
    }

    /** `-PliveAccounts=hesap1,hesap2` ile x.com'dan canlı veri çeker. */
    @Test
    fun fetchesLive() = runBlocking {
        val accounts = System.getProperty("liveAccounts").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        assumeTrue(accounts.isNotEmpty())
        val scraper = TwitterScraper()
        for (account in accounts) {
            val result = scraper.fetch(account)
            println("$account -> $result".take(400))
            assertTrue("$account: $result", result is ScrapeResult.Success)
            result as ScrapeResult.Success
            assertNotNull(result.profile)
            assertTrue(result.posts.isNotEmpty())
            result.posts.forEach { println("  ${it.id} ${it.authorHandle} ${it.text.take(60).replace('\n', ' ')}") }
        }
    }

    private fun jsEscape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
