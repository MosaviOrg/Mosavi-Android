package io.mosavi.android.sdk.model

class DBException(val isWCDB: Boolean, val code: Int, override val message: String?) :
    Exception()