package io.mosavi.android.base.util

import androidx.appcompat.app.AppCompatActivity
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.DBException
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.util.L
import io.mosavi.android.service_interface.UpgradeCheckService
import com.hjq.toast.Toaster
import com.tencent.wcdb.base.WCDBException
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import okio.IOException
import java.net.SocketTimeoutException

fun <T> Flow<T>.catchDBException(handler: suspend (DBException) -> Unit): Flow<T> =
    catch { exception ->
        L.e(exception)
        if (MossSDK.isDebug) {
            Toaster.show(exception.message)
        }
        if (exception is WCDBException) {
            handler(DBException(true, exception.code.value(), exception.message))
        } else {
            handler(DBException(false, -1, exception.toString()))
        }
    }

fun <T> Flow<T>.catchApiHttpException(handler: suspend (ApiHttpException) -> Unit): Flow<T> =
    catch { exception ->
        L.e(exception)
        val e: ApiHttpException = exception as? ApiHttpException
            ?: when {
                exception is IOException && exception.message == "Canceled" ->
                    ApiHttpException(0, exception.toString())

                // Timeouts get their own code: the request result is unknown (the server may have processed it successfully),
                // so callers must handle it specially, e.g. invalidate the idempotency key after an order creation timeout
                exception is SocketTimeoutException ->
                    ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, exception.toString())

                else -> ApiHttpException(-1, exception.toString())
            }
        // Only go through the global when branch when the business needs fallback handling;
        // silent callers (e.g. home page prefetch) explicitly set isNotHandle to false, skipping the global dialog / routing.
        if (e.isNotHandle) {
            when (e.code) {
                ApiError.APP_VERSION_TOO_OLD_ERROR -> {
                    ActivityManager.getCurrentActivity()?.let { activity ->
                        if (activity is AppCompatActivity) {
                            e.isNotHandle = false
                            val upgradeCheckService =
                                UpgradeCheckService::class.service(RouterMap.UpgradeChecker.UPGRADE_CHECKER)
                            upgradeCheckService?.checkAppVersionTooOldUpgrade(activity.supportFragmentManager)
                        }
                    }
                }

                ApiError.GROUP_VERSION_MISMATCH_ERROR, ApiError.GROUP_PERMISSION_DENIED -> {
                    Toaster.show(ApiError.convert(e).message)
                    GroupOperateManager.syncGroupData(e.groupId)
                }

                ApiError.GROUP_MEMBER_MISMATCH_ERROR -> {
                    Toaster.show(ApiError.convert(e).message)
                    GroupOperateManager.syncGroupData(e.groupId, 0)
                }

                ApiError.GROUP_NOT_FOUND_ERROR, ApiError.GROUP_ADMIN_LIMIT_EXCEEDED_ERROR,
                ApiError.GROUP_ALREADY_EXISTS_ERROR, ApiError.GROUP_MEMBER_NOT_FOUND_ERROR,
                ApiError.GROUP_NOT_GROUP_OWNER_ERROR, ApiError.GROUP_ALREADY_DISBANDED_ERROR,
                ApiError.GROUP_JOIN_REQUEST_NOT_FOUND_ERROR, ApiError.GROUP_JOIN_REQUEST_EXPIRED_ERROR,
                ApiError.GROUP_USER_GROUP_LIMIT_EXCEEDED_ERROR, ApiError.GROUP_USER_OWNED_GROUP_LIMIT_EXCEEDED_ERROR,
                ApiError.GROUP_USER_ADMIN_GROUP_LIMIT_EXCEEDED_ERROR, ApiError.GROUP_NAME_TOO_LONG_ERROR,
                ApiError.GROUP_NOTICE_TOO_LONG_ERROR, ApiError.GROUP_MEMBER_ALIAS_TOO_LONG_ERROR,
                ApiError.GROUP_BATCH_SIZE_LIMIT_EXCEEDED_ERROR, ApiError.GROUP_REQUEST_PARAMS_ERROR,
                ApiError.GROUP_OWNER_TRANSFER_REPEAT_ERROR, ApiError.GROUP_OWNER_TRANSFER_INVALIDATE_ERROR,
                ApiError.NEED_SUBMIT_FEEDBACK_ERROR -> {
                    Toaster.show(ApiError.convert(e).message)
                }
            }
        }
        handler(e)
    }