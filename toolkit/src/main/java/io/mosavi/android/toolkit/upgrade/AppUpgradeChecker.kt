package io.mosavi.android.toolkit.upgrade

import androidx.fragment.app.FragmentManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.res.AppUpgrade
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.MoshiUtil
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.toolkit.data.ToolkitRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Buffer

object AppUpgradeChecker {

    private const val UPDATE_VERSION_KEY = "update_versions"

    fun check(
        supportFragmentManager: FragmentManager,
        isIgnoreForceUpdate: Boolean = false,
        title: String? = null,
        content: String? = null
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            // Switching foreground/background would show the dialog repeatedly, so first check whether one already exists
            if (hasUpgradeDialog(supportFragmentManager)) return@launch
            ToolkitRepository.upgrade().catchApiHttpException { L.e(it) }.collect { update ->
                if (update.forcedUpdate == true) {
                    if (!hasUpgradeDialog(supportFragmentManager)) {
                        AppUpgradeDialogFragment.newInstance(update)
                            ?.show(supportFragmentManager, AppUpgradeDialogFragment.TAG)
                    }
                } else {
                    update.version?.let { v ->
                        if (v.isEmpty()) {
                            return@collect
                        }
                        val bytes = MossKV.getNormalKV().getBytes(UPDATE_VERSION_KEY, null)
                        bytes?.let {
                            val buffer = Buffer().write(bytes)
                            var versions = MoshiUtil.fromJson<MutableMap<String, Int>>(buffer)
                            if (versions?.contains(v) == true) {
                                val currentCount = versions.getValue(v)
                                if ((update.noticeMaxTimes ?: 0) >= currentCount) {
                                    showUpdateDialog(
                                        supportFragmentManager,
                                        update,
                                        isIgnoreForceUpdate,
                                        title,
                                        content
                                    )
                                    versions[v] = currentCount + 1
                                    MossKV.getNormalKV().putBytes(
                                        UPDATE_VERSION_KEY,
                                        versions.toJson().toByteArray()
                                    )
                                }
                            } else {
                                if (versions == null) {
                                    versions = mutableMapOf()
                                }
                                showUpdateDialog(
                                    supportFragmentManager,
                                    update,
                                    isIgnoreForceUpdate,
                                    title,
                                    content
                                )
                                versions[v] = 1
                                MossKV.getNormalKV()
                                    .putBytes(UPDATE_VERSION_KEY, versions.toJson().toByteArray())
                            }
                        } ?: kotlin.run {
                            showUpdateDialog(
                                supportFragmentManager,
                                update,
                                isIgnoreForceUpdate,
                                title,
                                content
                            )
                            MossKV.getNormalKV().putBytes(
                                UPDATE_VERSION_KEY,
                                mapOf(v to 1).toJson().toByteArray()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun showUpdateDialog(
        manager: FragmentManager,
        update: AppUpgrade,
        isIgnoreForceUpdate: Boolean = false,
        title: String? = null,
        content: String? = null
    ) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                // Check for duplicates again before showing the dialog
                if (hasUpgradeDialog(manager)) return@launch
                AppUpgradeDialogFragment.newInstance(update, isIgnoreForceUpdate, title, content)
                    ?.showNow(manager, AppUpgradeDialogFragment.TAG)
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    private suspend fun hasUpgradeDialog(manager: FragmentManager): Boolean {
        return withContext(Dispatchers.Main) {
            val f = manager.findFragmentByTag(AppUpgradeDialogFragment.TAG)
            f is AppUpgradeDialogFragment && f.isAdded
        }
    }
}