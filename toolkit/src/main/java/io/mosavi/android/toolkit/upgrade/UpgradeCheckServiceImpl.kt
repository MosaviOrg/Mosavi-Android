package io.mosavi.android.toolkit.upgrade


import androidx.fragment.app.FragmentManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.service_interface.UpgradeCheckService
import com.xiaojinzi.component.anno.ServiceAnno


@ServiceAnno(
    value = [UpgradeCheckService::class],
    name = [RouterMap.UpgradeChecker.UPGRADE_CHECKER]
)
class UpgradeCheckServiceImpl : UpgradeCheckService {
    override fun checkAppVersionTooOldUpgrade(supportFragmentManager: FragmentManager) {
        AppUpgradeChecker.check(
            supportFragmentManager, true,
            getStr(R.string.universal_app_update_required_popup_title),
            getStr(R.string.group_error_app_version_too_low_toast) + ApiError.APP_VERSION_TOO_OLD_ERROR
        )
    }

    override fun checkUpgrade(supportFragmentManager: FragmentManager) {
        AppUpgradeChecker.check(supportFragmentManager)
    }

}