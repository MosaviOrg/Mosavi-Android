package io.mosavi.android.sdk.model.req

/**
 * Request body for QR code scheme validation.
 *
 * Reported to the server for fallback validation when the local allowlist does not recognize the scheme. [scheme] contains only the protocol name
 * (e.g. `potato`), without `://`, path or query; the server lowercases it before checking the allowlist.
 */
data class PreviewQRCodeParams(
    val scheme: String,
)
