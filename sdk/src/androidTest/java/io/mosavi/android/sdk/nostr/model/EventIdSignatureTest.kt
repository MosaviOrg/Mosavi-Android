package io.mosavi.android.sdk.nostr.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * hasValidIdAndSignature must bind the signature to the content: a forged bridge that keeps the real id/sig/pubkey but swaps the content must be rejected.
 * Lives in androidTest because secp256k1 only depends on the Android JNI build, which JVM unit tests cannot load.
 */
@RunWith(AndroidJUnit4::class)
class EventIdSignatureTest {

    private val member = KeyUtils.generateKeys()
    private val genKey = KeyUtils.generateKeys()
    private val bridge = Event.crateBridge(genKey.pubkey, "{\"content\":\"hi\"}", member)

    @Test
    fun genuineBridgeIsValid() {
        assertTrue(bridge.hasValidIdAndSignature())
    }

    @Test
    fun swappedContentIsInvalid() {
        assertFalse(bridge.copy(content = bridge.content + "x").hasValidIdAndSignature())
    }

    @Test
    fun swappedTagsAreInvalid() {
        // Bridges are created without tags, so any added tag changes the id
        assertFalse(bridge.copy(tags = listOf(listOf("p", genKey.pubkey))).hasValidIdAndSignature())
    }

    /** The signature-only check accepts the forged event, which is why receive paths must not use it (#2644). */
    @Test
    fun signatureOnlyCheckAcceptsForgedContent() {
        val forged = bridge.copy(content = "forged", tags = listOf(listOf("p", genKey.pubkey)))
        assertTrue(forged.hasVerifiedSignature())
        assertFalse(forged.hasValidIdAndSignature())
    }

    @Test
    fun malformedSignatureIsInvalidWithoutThrowing() {
        assertFalse(bridge.copy(sig = "zz").hasValidIdAndSignature())
    }
}
