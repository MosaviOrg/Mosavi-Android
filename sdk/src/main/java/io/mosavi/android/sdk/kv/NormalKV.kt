package io.mosavi.android.sdk.kv

import com.tencent.mmkv.MMKV

/**
 * General-purpose KV storage; cryptKey is protected by the Android Keystore
 */
internal class NormalKV(cryptKey: String) :
	AbsKV(MMKV.mmkvWithID("mmkv", MMKV.SINGLE_PROCESS_MODE, cryptKey))
