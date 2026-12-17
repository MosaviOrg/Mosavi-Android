package io.mosavi.android.sdk.kv

import com.tencent.mmkv.MMKV

/**
 * Encrypted KV storage
 * id: public key
 * cryptKey: nostr private key
 */
internal class SecretKV(kv: MMKV) : AbsKV(kv)