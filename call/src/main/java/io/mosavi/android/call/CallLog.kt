package io.mosavi.android.call

import io.mosavi.android.sdk.util.L

/**
 * Unified tag for call logs.
 *
 * All logs of one call share the same `call:{callId}`, so filtering logs by this tag pulls every log along the chain
 * from api / ws / sdk / telecom / ui at once, matching the server's `call_id`.
 *
 * Messages start with `[source]`; sources are `api / ws / push / sdk / telecom / deadline / ui / cmd`.
 */
internal fun callLog(callId: String?): L.Tagged =
    if (callId.isNullOrEmpty()) moduleLog else L.tag("$MODULE_TAG:$callId")

/** Used when there is no callId yet (module init, Telecom fallback, ringtone failure), so logs can at least be filtered by module. */
internal val moduleLog: L.Tagged = L.tag(MODULE_TAG)

private const val MODULE_TAG = "call"
