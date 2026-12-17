package io.mosavi.android.media_preview.filetrasnfer

import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.media_preview.R
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster

object FilePickerManager {

    private var pickerResult: ActivityResultLauncher<String>? = null
    private var pickerResultCallback: ((Triple<String, Uri, Long>) -> Unit)? = null

    fun pickerFile(callback: (Triple<String, Uri, Long>) -> Unit) {
        pickerResult?.launch("*/*")
        pickerResultCallback = callback
    }

    fun init(activity: FragmentActivity?) {
        activity?.lifecycle?.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                registerResult(activity)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                unRegisterResult()
            }
        })
    }

    private fun registerResult(activity: FragmentActivity?) {
        pickerResult =
            activity?.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                uri?.let { u ->
                    try {
                        activity.contentResolver.query(
                            u, arrayOf(MediaStore.Files.FileColumns.DISPLAY_NAME), null, null, null
                        )?.use { cursor ->
                            val nameIndex =
                                cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                            if (cursor.moveToFirst()) {
                                val name = cursor.getString(nameIndex)
                                L.d("$name  $uri")

                                val size: Long = if (sizeIndex != -1) {
                                    cursor.getLong(sizeIndex)
                                } else {
                                    try {
                                        activity.contentResolver.openInputStream(u)
                                            ?.readBytes()?.size?.toLong() ?: 0
                                    } catch (e: Throwable) {
                                        L.d(e)
                                        0
                                    }
                                }
                                val maxFileSize = FileRepository.getFileMaxSize()
                                if (size > maxFileSize) {
                                    Toaster.show(
                                        getStr(
                                            R.string.file_size_tips_android,
                                            "${FileRepository.getFileMaxSizeByMB()}MB"
                                        )
                                    )
                                } else {
                                    pickerResultCallback?.invoke(Triple(name, u, size))
                                }
                            }
                        }
                    } catch (e: Exception) {
                        L.e(e)
                    }
                }
            }
    }

    private fun unRegisterResult() {
        pickerResult = null
        pickerResultCallback = null
    }

}