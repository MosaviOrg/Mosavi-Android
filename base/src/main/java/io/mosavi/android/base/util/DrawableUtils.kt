package io.mosavi.android.base.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import android.view.View

object DrawableUtils {

    private fun drawableToBitmap(drawable: Drawable?): Bitmap? {
        return if (drawable is BitmapDrawable) {
            drawable.bitmap
        } else {
            null
        }
    }

    private fun convertHardwareBitmapToSoftware(bitmap: Bitmap): Bitmap {
        val softwareBitmap =
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(softwareBitmap)
        canvas.drawBitmap(bitmap.copy(Bitmap.Config.ARGB_8888, false), 0f, 0f, null)
        return softwareBitmap
    }

    fun applyBlur(context: Context, drawable: Drawable?): Drawable? {
        var bitmap: Bitmap = drawableToBitmap(drawable) ?: return drawable
        bitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
            convertHardwareBitmapToSoftware(bitmap)
        } else {
            bitmap
        }
        val outputBitmap = Bitmap.createBitmap(bitmap)

        val renderScript = RenderScript.create(context)
        val input = Allocation.createFromBitmap(renderScript, bitmap)
        val output = Allocation.createFromBitmap(renderScript, outputBitmap)

        val scriptIntrinsicBlur =
            ScriptIntrinsicBlur.create(renderScript, Element.U8_4(renderScript))
        scriptIntrinsicBlur.setRadius(25F)
        scriptIntrinsicBlur.setInput(input)
        scriptIntrinsicBlur.forEach(output)
        output.copyTo(outputBitmap)
        renderScript.destroy()
        return BitmapDrawable(context.resources, outputBitmap)
    }

    fun viewSnapshot(view: View): Bitmap {
        view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }
}