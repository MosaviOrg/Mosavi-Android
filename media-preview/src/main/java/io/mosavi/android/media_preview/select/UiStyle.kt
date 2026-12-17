package io.mosavi.android.media_preview.select

import androidx.core.content.ContextCompat
import io.mosavi.android.sdk.MossSDK
import com.luck.picture.lib.style.BottomNavBarStyle
import com.luck.picture.lib.style.PictureSelectorStyle
import com.luck.picture.lib.style.SelectMainStyle
import com.luck.picture.lib.style.TitleBarStyle
import com.luck.picture.lib.utils.DensityUtil

object UiStyle {

    fun createUiStyle(): PictureSelectorStyle {
        val style = PictureSelectorStyle()
        val context = MossSDK.getContext()
        // Main style
        val numberSelectMainStyle = SelectMainStyle()
        numberSelectMainStyle.isSelectNumberStyle = true
        numberSelectMainStyle.isPreviewSelectNumberStyle = false
        numberSelectMainStyle.isPreviewDisplaySelectGallery = true
        numberSelectMainStyle.selectBackground =
            com.luck.picture.lib.R.drawable.ps_default_num_selector
        numberSelectMainStyle.previewSelectBackground =
            com.luck.picture.lib.R.drawable.ps_preview_checkbox_selector
        numberSelectMainStyle.selectNormalBackgroundResources =
            com.luck.picture.lib.R.drawable.ps_select_complete_normal_bg
        numberSelectMainStyle.selectNormalTextColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_53575e)
        numberSelectMainStyle.setSelectNormalText(com.luck.picture.lib.R.string.ps_send)
        numberSelectMainStyle.adapterPreviewGalleryBackgroundResource =
            com.luck.picture.lib.R.drawable.ps_preview_gallery_bg
        numberSelectMainStyle.adapterPreviewGalleryItemSize =
            DensityUtil.dip2px(context, 52f)
        numberSelectMainStyle.setPreviewSelectText(com.luck.picture.lib.R.string.ps_select)
        numberSelectMainStyle.previewSelectTextSize = 14
        numberSelectMainStyle.previewSelectTextColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_white)
        numberSelectMainStyle.previewSelectMarginRight =
            DensityUtil.dip2px(context, 6f)
        numberSelectMainStyle.selectBackgroundResources =
            com.luck.picture.lib.R.drawable.ps_select_complete_bg
        numberSelectMainStyle.setSelectText(com.luck.picture.lib.R.string.ps_send_num)
        numberSelectMainStyle.selectTextColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_white)
        numberSelectMainStyle.mainListBackgroundColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_black)
        numberSelectMainStyle.isCompleteSelectRelativeTop = true
        numberSelectMainStyle.isPreviewSelectRelativeBottom = true
        numberSelectMainStyle.isAdapterItemIncludeEdge = false


        // Header TitleBar style
        val numberTitleBarStyle = TitleBarStyle()
        numberTitleBarStyle.isHideCancelButton = true
        numberTitleBarStyle.isAlbumTitleRelativeLeft = true

        numberTitleBarStyle.titleAlbumBackgroundResource =
            com.luck.picture.lib.R.drawable.ps_album_bg

        numberTitleBarStyle.titleDrawableRightResource =
            com.luck.picture.lib.R.drawable.ps_ic_grey_arrow
        numberTitleBarStyle.previewTitleLeftBackResource =
            com.luck.picture.lib.R.drawable.ps_ic_normal_back


        // Bottom NavBar style
        val numberBottomNavBarStyle = BottomNavBarStyle()
        numberBottomNavBarStyle.bottomPreviewNarBarBackgroundColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_half_grey)
        numberBottomNavBarStyle.setBottomPreviewNormalText(com.luck.picture.lib.R.string.ps_preview)
        numberBottomNavBarStyle.bottomPreviewNormalTextColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_9b)
        numberBottomNavBarStyle.bottomPreviewNormalTextSize = 16
        numberBottomNavBarStyle.isCompleteCountTips = false
        numberBottomNavBarStyle.setBottomPreviewSelectText(com.luck.picture.lib.R.string.ps_preview_num)
        numberBottomNavBarStyle.bottomPreviewSelectTextColor =
            ContextCompat.getColor(context, com.luck.picture.lib.R.color.ps_color_white)
        style.bottomBarStyle = numberBottomNavBarStyle
        style.titleBarStyle = numberTitleBarStyle
        style.selectMainStyle = numberSelectMainStyle
        return style
    }
}