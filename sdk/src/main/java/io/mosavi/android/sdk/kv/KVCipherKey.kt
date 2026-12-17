package io.mosavi.android.sdk.kv

import io.mosavi.android.sdk.util.AccountKeyDerivation
import java.util.Base64

/**
 * MMKV crypt key for the per-account KV ([MossKV.initSecret]), derived from the private key with its own label so it
 * is independent of the database key ([io.mosavi.android.sdk.repo.DBCipherKey]):
 *
 * `HKDF-SHA256(ikm = hex-decoded private key, salt = "moss-kv-v1", info = "moss-kv-v1|" + lowercase(pubkey), L = 12)`,
 * Base64-encoded (no padding).
 *
 * MMKV takes the crypt key as a String, uses AES-128 and keeps at most 16 bytes of the key. 12 bytes encode to exactly
 * 16 ASCII characters, so the whole derived key (96 bits) is used. Before this change MMKV got the private key hex,
 * so its key was the first 16 hex characters of the private key itself.
 *
 * Changing the key makes data written with the old key unreadable, and there is no migration. MMKV does not detect a
 * wrong key: its CRC is computed over the ciphertext, so the check still passes and the old values simply can't be read
 * back. They are not guaranteed to be deleted. Affected data includes message drafts (lost, not rebuilt), the
 * recalled-message cache, sync state and cursors (re-synced), the unread friend-request count and the bot pubkey.
 */
internal object KVCipherKey {

    /** Domain separation label. Changing it makes every existing account KV unreadable. */
    const val KEY_DERIVATION_LABEL = "moss-kv-v1"

    /** Derived bytes; Base64 of 12 bytes is exactly MMKV's 16-byte key limit. */
    private const val DERIVED_KEY_BYTES = 12

    /** MMKV keeps at most this many bytes of the crypt key. */
    const val MMKV_MAX_KEY_BYTES = 16

    /**
     * @throws IllegalArgumentException If the private key is empty or not valid hex.
     */
    fun derive(privateKeyHex: String, pubKey: String): String {
        val key = AccountKeyDerivation.derive(privateKeyHex, pubKey, KEY_DERIVATION_LABEL, DERIVED_KEY_BYTES)
        try {
            return Base64.getEncoder().withoutPadding().encodeToString(key)
        } finally {
            key.fill(0)
        }
    }
}
