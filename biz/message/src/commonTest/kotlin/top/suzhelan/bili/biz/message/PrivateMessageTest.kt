package top.suzhelan.bili.biz.message

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.suzhelan.bili.biz.message.api.PrivateMessageApi
import top.suzhelan.bili.biz.message.api.PrivateMessageService
import top.suzhelan.bili.biz.message.api.encodeTextMessage
import top.suzhelan.bili.biz.message.api.textMessageError
import top.suzhelan.bili.biz.message.entity.ChatHistory
import top.suzhelan.bili.biz.message.entity.ChatRecord
import top.suzhelan.bili.biz.message.entity.SentTextMessage
import top.suzhelan.bili.biz.message.viewmodel.MessageLoad
import top.suzhelan.bili.biz.message.viewmodel.PrivateConversationController
import top.suzhelan.bili.shared.navigation.SharedScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PrivateMessageTest {
    private val conversation = SharedScreen.PrivateMessage(42, 1, "测试用户")

    @Test
    fun textSendUsesDocumentedFormAndPreservesMessageKey() = runTest {
        var sent = 0
        val text = "你好\n\"测试\""
        val messageKey = "18446744073709551614"
        val api = PrivateMessageApi(
            post = { url, mid, query, form, referer ->
                sent++
                assertEquals("https://api.vc.bilibili.com/web_im/v1/web_im/send_msg", url)
                assertEquals("https://message.bilibili.com/", referer)
                assertEquals(7L, mid)
                assertEquals("7", query["w_sender_uid"])
                assertEquals("42", query["w_receiver_id"])
                assertEquals(form["msg[dev_id]"], query["w_dev_id"])
                assertEquals("7", form["msg[sender_uid]"])
                assertEquals("42", form["msg[receiver_id]"])
                assertEquals("1", form["msg[receiver_type]"])
                assertEquals("1", form["msg[msg_type]"])
                assertEquals("1234", form["msg[timestamp]"])
                assertEquals(encodeTextMessage(text), form["msg[content]"])
                buildJsonObject {
                    put("data", buildJsonObject {
                        put("msg_key", messageKey)
                        put("msg_content", encodeTextMessage(text))
                        put("key_hit_infos", buildJsonObject { put("toast", "平台提示") })
                    })
                }
            },
            now = { 1234L },
            deviceId = "test-device",
        )
        assertEquals(SentTextMessage(messageKey, text, 1234, "平台提示"), api.sendText(conversation, 7, text))
        assertEquals(1, sent)
        assertNotNull(textMessageError(" "))
        assertNotNull(textMessageError("你".repeat(701)))
        assertNull(textMessageError("你好"))
    }

    @Test
    fun historyPaginationAndReadConfirmationOnlyAtLatest() = runTest {
        val fake = FakeService()
        fake.latest = historyPage(listOf(record("20"), record("18")), hasMore = true)
        fake.older = historyPage(listOf(record("16"), record("14")))
        val controller = PrivateConversationController(backgroundScope, conversation, 7, fake) { true }
        controller.resume()
        runCurrent()
        assertEquals(listOf<String?>(null), fake.historyCursors)
        assertEquals(listOf("20"), fake.acks)
        assertEquals(listOf("seq:20", "seq:18"), controller.messages.state.value.items.map { it.id })
        controller.setLatestVisible(false)
        controller.messages.load(MessageLoad.More)
        runCurrent()
        assertEquals(listOf(null, "18"), fake.historyCursors)
        assertEquals(listOf("seq:20", "seq:18", "seq:16", "seq:14"), controller.messages.state.value.items.map { it.id })
        fake.latest = historyPage(listOf(record("22"), record("20"), record("18")), hasMore = true)
        controller.messages.load()
        runCurrent()
        assertEquals(listOf("20"), fake.acks)
        controller.setLatestVisible(true)
        runCurrent()
        assertEquals(listOf("20", "22"), fake.acks)
        controller.pause()
        val count = fake.historyCursors.size
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(count, fake.historyCursors.size)
    }

    @Test
    fun sendIsExplicitAndNotDuplicatedAndHistoryReconcilesReceipt() = runTest {
        val fake = FakeService()
        val controller = PrivateConversationController(backgroundScope, conversation, 7, fake) { true }
        controller.updateDraft("你好")
        controller.resume()
        runCurrent()
        assertTrue(fake.sentTexts.isEmpty())
        controller.send()
        controller.send()
        runCurrent()
        assertEquals(listOf("你好"), fake.sentTexts)
        assertTrue(controller.composer.value.sending)
        fake.sendResult.complete(SentTextMessage("12345678901234567890", "你好", 1234))
        runCurrent()
        assertFalse(controller.composer.value.sending)
        assertEquals("", controller.composer.value.draft)
        assertEquals(1, controller.composer.value.sentCount)
        assertEquals("key:12345678901234567890", controller.localMessages.value.single().id)
        fake.latest = historyPage(listOf(record("1", "12345678901234567890")))
        controller.messages.load()
        runCurrent()
        assertTrue(controller.localMessages.value.isEmpty())
        assertEquals("key:12345678901234567890", controller.messages.state.value.items.single().id)
        controller.pause()
    }

    @Test
    fun failureRetainsDraftAndNeverAutomaticallyResends() = runTest {
        val fake = FakeService()
        var current = true
        val controller = PrivateConversationController(backgroundScope, conversation, 7, fake) { current }
        controller.resume()
        controller.updateDraft("别丢失草稿")
        controller.send()
        runCurrent()
        fake.sendResult.completeExceptionally(IllegalStateException("connection lost"))
        runCurrent()
        assertFalse(controller.composer.value.sending)
        assertEquals("别丢失草稿", controller.composer.value.draft)
        assertNotNull(controller.composer.value.error)
        assertTrue(controller.localMessages.value.isEmpty())
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(listOf("别丢失草稿"), fake.sentTexts)
        current = false
        controller.send()
        runCurrent()
        assertEquals(listOf("别丢失草稿"), fake.sentTexts)
        controller.pause()
    }

    private class FakeService : PrivateMessageService {
        var latest = historyPage(emptyList())
        var older = historyPage(emptyList())
        val historyCursors = mutableListOf<String?>()
        val acks = mutableListOf<String>()
        val sentTexts = mutableListOf<String>()
        val sendResult = CompletableDeferred<SentTextMessage>()
        override suspend fun history(conversation: SharedScreen.PrivateMessage, end: String?): ChatHistory {
            historyCursors += end
            return if (end == null) latest else older
        }
        override suspend fun acknowledge(conversation: SharedScreen.PrivateMessage, sequence: String) {
            acks += sequence
        }
        override suspend fun sendText(
            conversation: SharedScreen.PrivateMessage,
            accountId: Long,
            text: String,
        ): SentTextMessage {
            sentTexts += text
            return sendResult.await()
        }
    }

    companion object {
        private fun record(seq: String, key: String? = null) = ChatRecord(
            senderId = 42,
            sequence = JsonPrimitive(seq),
            type = 1,
            timestamp = 1234,
            content = encodeTextMessage("你好"),
            messageKey = key?.let { JsonPrimitive(it) },
        )
        private fun historyPage(records: List<ChatRecord>, hasMore: Boolean = false) = ChatHistory(
            messages = records,
            hasMore = if (hasMore) 1 else 0,
            minSeqno = records.lastOrNull()?.sequence ?: JsonPrimitive("0"),
            maxSeqno = records.firstOrNull()?.sequence ?: JsonPrimitive("0"),
        )
    }
}
