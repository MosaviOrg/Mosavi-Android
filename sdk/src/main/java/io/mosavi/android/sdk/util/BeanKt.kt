package io.mosavi.android.sdk.util


fun Long.timestampSec(): Long {
    return this / 1000
}