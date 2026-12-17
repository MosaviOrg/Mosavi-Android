package io.mosavi.android.base.service

import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.service.IUserManager

object IUserManagerImpl : IUserManager {
    override fun getCurrentUser(): User? = UserManager.getCurrentUserProfile()
}