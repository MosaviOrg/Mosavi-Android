package io.mosavi.android.service_interface.moments

import io.mosavi.android.sdk.model.res.UserMomentsPreview
import kotlinx.coroutines.flow.Flow

interface MomentsService {

    /**
     * Gets the Moments preview content
     */
    fun fetchUserMomentsPreview(pubkey: String): Flow<UserMomentsPreview>

    /**
     * Removes a Moments block relationship (unblock)
     */
    fun removeBlockRelationship(pubkey: String, deleteTime: Long)


    /**
     * Adds a Moments block relationship (block)
     */
    fun reportBlockRelationship(pubkey: String, deleteTime: Long)


    /**
     * Reports a friend relationship
     */
    fun reportFriendShip(pubkey: String, time: Long)


    /**
     * Deletes a friend
     */
    fun reportDeleteRelationship(pubkey: String, deleteTime: Long)

}