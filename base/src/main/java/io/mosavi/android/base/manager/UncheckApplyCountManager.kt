package io.mosavi.android.base.manager

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.base.model.UnreadApplyData
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.util.concurrent.ConcurrentLinkedDeque

object UncheckApplyCountManager {

    private const val UNCHECK_APPLIES = "uncheck_friend_applies"

    private val listeners = ConcurrentLinkedDeque<UncheckApplyCountChangeListener>()

    private var uncheckApplies: ArrayList<UnreadApplyData>? = null

    fun init() {
        if (uncheckApplies == null) {
            try {
                val data = MossKV.getSecretKV().getBytes(UNCHECK_APPLIES, null)
                if (data != null) {
                    val inputStream = ByteArrayInputStream(data)
                    val ois = ObjectInputStream(inputStream)
                    val info = ois.readObject()
                    uncheckApplies = if (info != null) {
                        info as ArrayList<UnreadApplyData>
                    } else {
                        ArrayList()
                    }
                } else {
                    uncheckApplies = ArrayList()
                }
            } catch (e: Exception) {
                uncheckApplies = ArrayList()
            }
        }
    }

    fun getCount(): Int {
        if (uncheckApplies == null)
            init()
        val filter = uncheckApplies?.filter { it.isUnread }
        return filter?.size ?: 0
    }

    fun add(uncheckApply: UnreadApplyData) {
        if (uncheckApplies == null)
            init()
        val find = uncheckApplies?.find { it.id == uncheckApply.id && it.time == uncheckApply.time }
        if (find == null) {// Add it if not in the current unread list
            L.d("relationship add $uncheckApply")
            uncheckApplies?.add(uncheckApply)
            save()
        }
    }

    fun remove(uncheckApply: String?) {
        try {
            if (uncheckApply.isNullOrEmpty()) {
                return
            }
            if (uncheckApplies == null)
                init()
            var isChange = false
            uncheckApplies?.filterNotNull()?.forEach { item ->
                if (item != null && item.id == uncheckApply) {
                    item.isUnread = false
                    isChange = true
                }
            }
            if (isChange) {// Mark unread as read
                save()
            }
        } catch (e: Exception) {
            Log.e("UncheckApplyCount remove", e.message ?: "")
        }
    }

    fun clear() {
        if (!uncheckApplies.isNullOrEmpty()) {
            uncheckApplies?.forEach {
                it.isUnread = false
            }
            save()
        }
    }

    fun clearCurrent() {
        uncheckApplies = null
    }

    private fun save() {
        try {
            uncheckApplies?.removeIf { it.time < TimeUtils.get3DayAgo() } // Remove requests older than 3 days
            val baos = ByteArrayOutputStream()
            val oos = ObjectOutputStream(baos)
            oos.writeObject(uncheckApplies ?: listOf<UnreadApplyData>())
            oos.flush()
            val byteArray = baos.toByteArray()
            MossKV.getSecretKV().putBytes(UNCHECK_APPLIES, byteArray)
            listeners.forEach { listener ->
                val filter = uncheckApplies?.filter { it.isUnread }
                listener.onCountChange(filter?.size ?: 0)
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun addObservable(owner: LifecycleOwner, listener: UncheckApplyCountChangeListener) {
        listeners.remove(listener)
        listeners.add(listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                listeners.remove(listener)
            }
        })
    }

}

interface UncheckApplyCountChangeListener {
    fun onCountChange(count: Int)
}