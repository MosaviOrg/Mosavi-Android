package io.mosavi.android.sdk.kv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the off-by-one boundary of "migrated user decrypt failure -> bounded reset"
 * (MAX_RESOLVE_FAIL = 2): while the accumulated consecutive failure count stays below the
 * limit no reset happens (error is rethrown, blob kept, self-heal on next attempt); only
 * when the limit is reached is the store reset.
 *
 * Note: accumulation (commit persisting synchronously) is I/O behavior and needs an
 * instrumented test; this only locks the threshold check, the part most easily broken by
 * refactoring.
 */
class NormalKVKeyStoreResolveFailTest {

    @Test
    fun `first failure count 1 below limit no reset`() {
        assertFalse(NormalKVKeyStore.shouldReset(1))
    }

    @Test
    fun `second failure count 2 reaches limit reset`() {
        assertTrue(NormalKVKeyStore.shouldReset(2))
    }

    @Test
    fun `above limit still reset`() {
        assertTrue(NormalKVKeyStore.shouldReset(3))
    }
}
