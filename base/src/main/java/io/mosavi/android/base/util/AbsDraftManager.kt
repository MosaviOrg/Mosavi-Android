package io.mosavi.android.base.util

import android.os.Parcel
import android.os.Parcelable
import io.mosavi.android.base.manager.OnUserStateListener
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.req.account.User

abstract class AbsDraftManager<T : Parcelable> {

    private var drafts: ArrayList<T>? = null

    init {
        UserManager.addOnUserStateListener(object : OnUserStateListener {
            override fun onLogin(user: User) {

            }

            override fun onLogout(user: User) {
                drafts = null
            }
        })
    }

    fun getRealDrafts(): ArrayList<T> {
        drafts?.let { return it }
        val data = MossKV.getSecretKV().getBytes(getDraftKey(),
            null)
        val list = if (data != null) {
            byteArrayToDraftList(data, getParcelableCreator())
        } else {
            arrayListOf()
        }
        drafts = list
        return list
    }

    abstract fun getParcelableCreator(): Parcelable.Creator<T>

    abstract fun getDraftKey(): String

    fun getDraftAll(): List<T> {
        return getRealDrafts()
    }

    fun saveDrafts() {
        MossKV.getSecretKV().putBytes(getDraftKey(), draftListToByteArray(getRealDrafts()))
    }

    fun clear() {
        drafts?.clear()
        MossKV.getSecretKV().remove(getDraftKey())
    }

    fun add(draft: T?) {
        if (draft== null) return
        drafts?.add(draft)
        saveDrafts()
    }

    fun modify(onchange:(ArrayList<T>)-> ArrayList<T>){
        drafts = onchange(getRealDrafts())
        saveDrafts()
    }

    fun draftListToByteArray(data: List<T>): ByteArray? {
        try {
            val parcel = Parcel.obtain()
            parcel.writeTypedList(data)
            val byteArray = parcel.marshall()
            parcel.recycle()
            return byteArray
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    private fun byteArrayToDraftList(
        byteArray: ByteArray, creator: Parcelable.Creator<T>
    ): ArrayList<T> {
        val draftList = ArrayList<T>()
        try {
            val parcel = Parcel.obtain()
            parcel.unmarshall(byteArray, 0, byteArray.size)
            parcel.setDataPosition(0)
            parcel.readTypedList(draftList, creator)
            parcel.recycle()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return draftList
    }

}