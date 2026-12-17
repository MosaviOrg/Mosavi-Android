package io.mosavi.android.sdk.nostr.model

import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import fr.acinq.secp256k1.Hex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Received events must be rejected when their content, tags or other signed fields no longer hash to the declared id,
 * even though the original id and signature are kept (#2644). [Event.hasVerifiedSignature] alone accepts such events
 * because it only checks the signature against the declared id.
 *
 * Runs on the JVM: these cases fail at the id check before the signature is looked at, so secp256k1 (Android JNI only)
 * is never loaded. The "genuine event passes both checks" case is in androidTest EventIdSignatureTest.
 */
class EventIdBindingTest {

    /**
     * NIP-01 id computed independently in Python:
     * sha256(json.dumps([0, pubkey, created_at, kind, tags, content], separators=(",", ":"), ensure_ascii=False)).
     * The content covers quotes, a newline, a tab, slashes, HTML characters, non-ASCII and a surrogate pair.
     */
    private val relayMessage = """["EVENT","sub1",{"id":"44ceb5e37f3a8f6ceb5ac2fede0c5f619b042ef0a0103b70a81e9e5149c96913","pubkey":"f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9","created_at":1734400000,"kind":1,"tags":[["p","79be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798"],["e","5c83da77af1dec6d7289834998ad7aafbd9e2191396d75ec3cc27f5a77226f36","wss://relay.example.com/"]],"content":"hi \"there\"\nhttps://example.com/a?b=c&d=<e>\té你好 😀 \\ end","sig":"${"ab".repeat(64)}"}]"""

    /** Parsed the same way as the relay client's EVENT handler (Client.onMessage). */
    private val event: Event = run {
        val msg = relayMessage.fromJson<List<Any>>()
        assertNotNull(msg)
        msg!![2].toJson().fromJson<Event>()!!
    }

    private fun Event.recomputedId() = Hex.encode(Event.generateId(pubkey, createdAt, kind, tags, content))

    @Test
    fun genuineEventIdSurvivesRelayParsing() {
        assertEquals(event.id, event.recomputedId())
    }

    /**
     * U+2028/U+2029 must be written verbatim in the id preimage (NIP-01; Moshi escapes them). Reference id computed
     * independently with Python `json.dumps(..., separators=(",", ":"), ensure_ascii=False)` and with Node
     * `JSON.stringify` (what nostr-tools `getEventHash` hashes); both give this value.
     */
    @Test
    fun lineAndParagraphSeparatorsAreWrittenVerbatim() {
        val tags = listOf(listOf("t", "line\u2028sep"), listOf("subject", "para\u2029sep"))
        val content = "a\u2028b\u2029c \\u2028 literal \u0001\u001f\u007f \"q\" \n\t\b\u000C\r end"
        val id = Event.generateId(event.pubkey, 1734400001, 1, tags, content)
        assertEquals("3b6a021674f92ef79fbaf6af33f1fe8e43654a8006e429f28f212a25f3c33568", Hex.encode(id))
    }

    /** Relays may send U+2028 escaped or raw; both parse to the same event and keep its NIP-01 id. */
    @Test
    fun relayEventWithLineSeparatorKeepsItsId() {
        val escaped = relayMessage("\\u2028")
        val raw = relayMessage("\u2028")
        listOf(escaped, raw).forEach { message ->
            val parsed = message.fromJson<List<Any>>()!![2].toJson().fromJson<Event>()!!
            assertEquals("a\u2028b", parsed.content)
            assertEquals(listOf(listOf("t", "x\u2028y")), parsed.tags)
            assertEquals(parsed.id, parsed.recomputedId())
            assertRejected(parsed.copy(content = "a b"))
        }
    }

    /** Apart from U+2028/U+2029 the preimage must stay byte-identical to the previous Moshi serialization. */
    @Test
    fun serializationMatchesMoshiForOtherCharacters() {
        val everyAscii = (0..0x7f).joinToString("") { it.toChar().toString() }
        val samples = listOf(everyAscii, event.content, "\u00e9\u4f60\ud83d\ude00\u2027\u202a\ufeff", "", "\\u2028")
        samples.forEach { text ->
            val tags = listOf(listOf("p", text), listOf(text), emptyList())
            assertEquals(
                listOf(0, event.pubkey, 1734400000L, 1, tags, text).toJson(),
                Event.serializeForId(event.pubkey, 1734400000L, 1, tags, text)
            )
        }
    }

    @Test
    fun changedContentWithOriginalIdAndSigIsRejected() {
        assertRejected(event.copy(content = event.content + "x"))
        assertRejected(event.copy(content = "forged"))
    }

    @Test
    fun changedTagsWithOriginalIdAndSigIsRejected() {
        assertRejected(event.copy(tags = event.tags.dropLast(1)))
        assertRejected(event.copy(tags = event.tags + listOf(listOf("p", "00".repeat(32)))))
        assertRejected(event.copy(tags = listOf(listOf("p", "11".repeat(32))) + event.tags.drop(1)))
        assertRejected(event.copy(tags = emptyList()))
    }

    @Test
    fun changedKindCreatedAtOrPubkeyWithOriginalIdAndSigIsRejected() {
        assertRejected(event.copy(kind = event.kind + 1))
        assertRejected(event.copy(createdAt = event.createdAt + 1))
        assertRejected(event.copy(pubkey = "79be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798"))
    }

    @Test
    fun malformedFieldsAreRejectedWithoutThrowing() {
        assertRejected(event.copy(id = ""))
        assertRejected(event.copy(id = "zz"))
        assertRejected(event.copy(pubkey = "not hex"))
    }

    /** EVENT message whose content is `a<sep>b` and whose tag is `["t","x<sep>y"]`, with `sep` inserted as given. */
    private fun relayMessage(sep: String): String {
        val pubkey = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"
        val tags = listOf(listOf("t", "x\u2028y"))
        val id = Hex.encode(Event.generateId(pubkey, 1734400002, 1, tags, "a\u2028b"))
        return """["EVENT","s",{"id":"$id","pubkey":"$pubkey","created_at":1734400002,"kind":1,""" +
            """"tags":[["t","x${sep}y"]],"content":"a${sep}b","sig":"${"ab".repeat(64)}"}]"""
    }

    private fun assertRejected(forged: Event) {
        assertFalse("forged event accepted: $forged", forged.hasValidIdAndSignature())
    }
}
