package io.mosavi.android.service_interface

import androidx.fragment.app.FragmentManager

interface UpgradeCheckService {

    fun checkAppVersionTooOldUpgrade(supportFragmentManager: FragmentManager)

    fun checkUpgrade(supportFragmentManager: FragmentManager)

}