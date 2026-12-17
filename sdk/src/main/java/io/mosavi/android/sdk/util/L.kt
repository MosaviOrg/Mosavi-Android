package io.mosavi.android.sdk.util

import android.util.Log
import java.util.Arrays


/**
 * Logging utility for debugging
 */
object L {

    private var sIsReleaseMode = true

    fun setDebugMode(isDebugMode: Boolean) {
        sIsReleaseMode = !isDebugMode
    }

    @JvmStatic
    fun v(t: Throwable?) {
        log(Log.VERBOSE, t, null)
    }

    @JvmStatic
    fun v(format: Any?, vararg args: Any?) {
        log(Log.VERBOSE, null, format, *args)
    }

    @JvmStatic
    fun v(t: Throwable?, format: Any?, vararg args: Any?) {
        log(Log.VERBOSE, t, format, *args)
    }

    @JvmStatic
    fun d(t: Throwable?) {
        log(Log.DEBUG, t, null)
    }

    @JvmStatic
    @Deprecated("Use d(format: () -> String) instead")
    fun d(format: Any?, vararg args: Any?) {
        log(Log.DEBUG, null, format, *args)
    }

    @JvmStatic
    fun i(t: Throwable?) {
        log(Log.INFO, t, null)
    }

    @JvmStatic
    fun i(format: Any?, vararg args: Any?) {
        log(Log.INFO, null, format, *args)
    }

    @JvmStatic
    fun i(t: Throwable?, format: Any?, vararg args: Any?) {
        log(Log.INFO, t, format, *args)
    }

    @JvmStatic
    fun w(t: Throwable?) {
        log(Log.WARN, t, null)
    }

    @JvmStatic
    fun w(format: Any?, vararg args: Any?) {
        log(Log.WARN, null, format, *args)
    }

    @JvmStatic
    fun w(t: Throwable?, format: Any?, vararg args: Any?) {
        log(Log.WARN, t, format, *args)
    }

    @JvmStatic
    fun e(t: Throwable?) {
        log(Log.ERROR, t, null)
    }

    @JvmStatic
    fun e(format: Any?, vararg args: Any?) {
        log(Log.ERROR, null, format, *args)
    }

    @JvmStatic
    fun e(t: Throwable?, format: Any?, vararg args: Any?) {
        log(Log.ERROR, t, format, *args)
    }

    fun d(format: () -> String) {
        if (sIsReleaseMode) {
            return
        }
        log(Log.DEBUG, null, format())
    }

    /**
     * Business flow logging. logcat uses the tag as is, so all logs of one flow (e.g. a call) can be
     * pulled out on a device by grepping the same word.
     *
     * Like other logs, nothing is written outside debug mode.
     *
     * ```
     * private val log = L.tag("call:$callId")
     * log.i("POST /accept ok")
     * log.e("join failed", cause)
     * ```
     */
    @JvmStatic
    fun tag(tag: String): Tagged = Tagged(tag)

    /**
     * Log handle bound to a tag.
     *
     * These logs don't carry the caller's class name and line number: log reads them at a fixed stack depth, and there is an extra call layer here
     * (possibly plus a Kotlin-synthesized default-argument frame), so the location would be wrong. Flow logs are located by tag
     * and content, not line numbers.
     */
    class Tagged internal constructor(private val tag: String) {

        fun d(message: String, t: Throwable? = null) = log(Log.DEBUG, t, message, explicitTag = tag)

        fun i(message: String, t: Throwable? = null) = log(Log.INFO, t, message, explicitTag = tag)

        fun w(message: String, t: Throwable? = null) = log(Log.WARN, t, message, explicitTag = tag)

        fun e(message: String, t: Throwable? = null) = log(Log.ERROR, t, message, explicitTag = tag)
    }

    fun de(format: () -> Throwable) {
        if (sIsReleaseMode) {
            return
        }
        log(Log.DEBUG, null, format())
    }

    private fun log(
        pType: Int,
        t: Throwable?,
        format: Any?,
        vararg args: Any?,
        explicitTag: String? = null,
    ) {
        try {
            if (sIsReleaseMode) {
                return
            }
            var contentBuilder = StringBuilder()
            try {
                if (format is String) {
                    val message = String.format(
                        format, *args
                    )
                    contentBuilder.append(message)
                }
            } catch (e: Exception) {
                contentBuilder.append("Log formatting error: ")
                contentBuilder.append(format.toString())
                e.printStackTrace()
            }
            val callSiteTag = if (explicitTag != null) {
                ""
            } else {
                val callSite = findCallSite(Thread.currentThread().stackTrace)
                if (callSite == null) {
                    ""
                } else {
                    val className = callSite.className.substringAfterLast('.')
                    contentBuilder.insert(0, "${callSite.methodName}(): ")
                    "$className<${callSite.lineNumber}>"
                }
            }
            // The business tag replaces the class name, so logs can be filtered by flow
            val tag = explicitTag ?: callSiteTag
            val content = contentBuilder.toString()

            if (content.length < 1000) {
                finalLog(pType, tag, content, t)
                return
            }

            // Maximum bytes per print
            val maxByteNum = 4000

            // Convert the string to a byte array
            var bytes = content.toByteArray()

            // Within the limit, print directly
            if (maxByteNum >= bytes.size) {
                finalLog(pType, tag, content, t)
                return
            }

            // Segment counter
            var count = 1

            // While beyond the limit, print in segments
            while (maxByteNum < bytes.size) {
                // Cut the string by byte length
                val subStr = cutStr(bytes, maxByteNum)

                // Print the log
                val desc = String.format("Segment(%s):%s", count++, subStr)
                finalLog(pType, tag, desc, t)

                // Slice out the bytes not yet printed
                bytes = Arrays.copyOfRange(bytes, subStr!!.toByteArray().size, bytes.size)
            }

            // Print the remainder
            finalLog(pType, tag, String.format("Segment(%s):%s", count, String(bytes)), t)
        } catch (e: Throwable) {
            // Swallow Errors too: the log writer's static initializer throws ExceptionInInitializerError before the SDK is up,
            // and logging paths (FCM cold start, unit tests) can run before initialization. Logging must never crash the caller.
            e.printStackTrace()
        }
    }

    internal fun findCallSite(stackTrace: Array<StackTraceElement>): StackTraceElement? {
        val loggerClassName = L::class.java.name
        return stackTrace.firstOrNull { element ->
            element.className != Thread::class.java.name &&
                element.className != "dalvik.system.VMStack" &&
                element.className != loggerClassName &&
                !element.className.startsWith(loggerClassName + "$")
        }
    }

    private fun finalLog(
        level: Int, tag: String, content: String, t: Throwable?
    ) {
        when (level) {
            Log.VERBOSE -> if (t != null) {
                Log.v(tag, content, t)
            } else {
                Log.v(tag, content)
            }

            Log.DEBUG -> if (t != null) {
                Log.d(tag, content, t)
            } else {
                Log.d(tag, content)
            }

            Log.INFO -> if (t != null) {
                Log.i(tag, content, t)
            } else {
                Log.i(tag, content)
            }

            Log.WARN -> if (t != null) {
                Log.w(tag, content, t)
            } else {
                Log.w(tag, content)
            }

            Log.ERROR -> if (t != null) {
                Log.e(tag, content, t)
            } else {
                Log.e(tag, content)
            }
        }
    }

    private fun cutStr(bytes: ByteArray?, subLength: Int): String? {
        // Bounds check
        if (bytes == null || subLength < 1) {
            return null
        }

        // Out of range, return directly
        if (subLength >= bytes.size) {
            return String(bytes)
        }

        // Copy a fixed-length byte array and convert it to a string
        val subStr = String(bytes.copyOf(subLength))

        // Subtract 1 to keep the string intact in case the last character was split
        return subStr.substring(0, subStr.length - 1)
    }

    /**
     * Sends the log to the platform immediately
     */
    fun reportLog(msg: String) {
        e(msg)
    }
}
