package io.mosavi.android.base.util

import io.mosavi.android.sdk.nostr.model.TextPreview
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.regex.Pattern

object TextPreviewManager {

    private val title = "og:title"

    private val description = "og:description"

    fun loadPreview(url: String, callback: (TextPreview?) -> Unit) {
        if (!url.startsWith("http")) return
        val callbackWeakReference = WeakReference(callback)

        val client = OkHttpClient.Builder().build()

        val request = Request.Builder().get().url(url).build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(
                call: Call,
                e: IOException,
            ) {
                e.printStackTrace()
            }

            override fun onResponse(
                call: Call,
                response: Response,
            ) {
                try {
                    response.use {
                        response.body?.let {
                            var ogTitle: String? = null
                            var ogDescription: String? = null
                            var defaultIcon: String? = null
                            val content = it.string()
                            val ogPattern =
                                "<meta\\s*property=\"($title|$description)\"\\s*content=\"([^\"]*)\"\\s*/?>"
                            val ogRegex = Pattern.compile(ogPattern)
                            val ogMatcher = ogRegex.matcher(content)
                            while (ogMatcher.find()) {
                                val property = ogMatcher.group(1)
                                if (property == title) {
                                    ogTitle = ogMatcher.group(2)
                                } else if (property == description) {
                                    ogDescription = ogMatcher.group(2)
                                }
                            }

                            val iconPattern =
                                "<link[^>]*rel=\"(icon|shortcut icon)\"[^>]*href=\"([^\"]*)\"[^>]*>"
                            val iconRegex = Pattern.compile(iconPattern)
                            val iconMatcher = iconRegex.matcher(content)
                            while (iconMatcher.find()) {
                                defaultIcon = iconMatcher.group(2)
                            }
                            val tp = if (ogTitle.isNullOrEmpty()) {
                                null
                            } else {
                                TextPreview(defaultIcon, ogTitle, ogDescription, url)
                            }
                            callbackWeakReference.get()?.invoke(tp)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        })
    }
}