package io.mosavi.android.moments.data

import io.mosavi.android.moments.data.MomentsRepository.service
import io.mosavi.android.moments.model.MomentsInteractionsData
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsRepliesData
import io.mosavi.android.moments.model.MomentsSquareData
import io.mosavi.android.moments.model.SpamReportReq
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.MomentsFeedReq
import io.mosavi.android.sdk.model.req.MomentsRelationReq
import io.mosavi.android.sdk.model.req.MomentsSettingReq
import io.mosavi.android.sdk.model.req.UserMomentsPreviewReq
import io.mosavi.android.sdk.model.res.ApiSourceResponse
import io.mosavi.android.sdk.model.res.UserMomentsPreview
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.util.toQueryMap
import kotlinx.coroutines.flow.Flow

object MomentsRepository : BaseRepository<ApiService>() {

    private fun service(): ApiService {
        return getService<ApiService>()
    }

    fun fetchMomentsList(
        req: MomentsFeedReq, cache: String?
    ): Flow<ApiSourceResponse<MomentsSquareData>> {
        return safeApiSourceRetrofitCall {
            service().fetchMomentsList(req.toQueryMap(), cache)
        }
    }

    fun fetchTargetUserMomentsList(
        req: MomentsFeedReq, cache: String?
    ): Flow<ApiSourceResponse<MomentsSquareData>> {
        return safeApiSourceRetrofitCall {
            service().fetchTargetUserMomentsList(req.toQueryMap(), cache)
        }
    }

    fun fetchUserMomentsPreview(req: UserMomentsPreviewReq): Flow<UserMomentsPreview> {
        return safeApiCacheRetrofitCall {
            service().fetchUserMomentsPreview(req.toQueryMap())
        }
    }

    suspend fun postMoments(body: CreateMomentsReq): Flow<MomentsPostData> {
        return safeApiCall {
            service().postMoments(body)
        }
    }

    suspend fun requestMomentsDetails(postId: String): Flow<MomentsPostData> {
        return safeApiCall {
            service().requestMomentsDetails(postId)
        }
    }

    suspend fun requestMomentsReplies(
        postId: String, req: MomentsFeedReq
    ): Flow<MomentsRepliesData> {
        return safeApiCall {
            service().requestMomentsReplies(postId, req.toQueryMap())
        }
    }

    suspend fun interactionsMomentsPost(
        postId: String, replyId: String, req: CreateMomentsReq
    ): Flow<MomentsInteractionsData> {
        return safeApiCall {
            if (replyId.isBlank()) {
                service().interactionsMomentsPost(postId, req)
            } else {
                service().interactionsMomentsReplyPost(postId, replyId, req)
            }
        }
    }

    suspend fun deleteMomentsPostInteractions(interactionId: String): Flow<Any> {
        return safeApiCall {
            service().deleteMomentsPostInteractions(interactionId)
        }
    }

    suspend fun deleteMomentsPost(postId: String): Flow<Any> {
        return safeApiCall {
            service().deleteMomentsPost(postId)
        }
    }

    suspend fun updateMomentsSettings(req: MomentsSettingReq): Flow<Any> {
        return safeApiCall {
            service().updateMomentsSettings(req)
        }
    }

    suspend fun syncMomentsRelation(body: MomentsRelationReq): Flow<Any> {
        return safeApiCall {
            service().syncMomentsRelation(body)
        }
    }

    /** The report API isn't part of the moments service; it always uses the default base url, not the debug domain of [service] */
    suspend fun submitSpamReport(body: SpamReportReq): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().submitSpamReport(body)
        }
    }

}