package io.mosavi.android.sdk.net.http

class ApiHttpException(val code: Int, override val message: String) : Exception() {

    /**
     * Marks whether feature modules still need to handle this exception as a fallback.
     *
     * - true (default): the feature module must handle it itself (toast / prompt / failure callback).
     *   FlowExt.catchApiHttpException also uses this to enter the global `when` fallback branch,
     *   and sets it to false once a case matches.
     * - false: this exception has already been handled somewhere (the global `when` showed a dialog / navigated /
     *   the caller declared silent), so downstream readers don't need to toast again.
     *
     * Currently two paths explicitly set it to false:
     *   1) the `when` branches inside FlowExt.catchApiHttpException
     *   2) when thrown by BaseRepository.safeApiCall(silent = true)
     */
    var isNotHandle = true

    /**
     * Used in group features
     */
    var groupId: String? = null
}
