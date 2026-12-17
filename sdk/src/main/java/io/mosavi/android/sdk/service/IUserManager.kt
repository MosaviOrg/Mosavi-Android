package io.mosavi.android.sdk.service

import io.mosavi.android.sdk.model.req.account.User

interface IUserManager {
    fun getCurrentUser(): User?
}