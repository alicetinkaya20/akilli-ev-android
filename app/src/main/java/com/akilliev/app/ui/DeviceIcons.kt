package com.akilliev.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import com.akilliev.app.R
import com.akilliev.app.model.DeviceType
import java.util.Locale

@DrawableRes
fun DeviceType.iconRes(): Int = when (this) {
    DeviceType.VACUUM -> R.drawable.ic_dev_vacuum
    DeviceType.AIR_PURIFIER -> R.drawable.ic_dev_purifier
    DeviceType.CAMERA -> R.drawable.ic_dev_camera
    DeviceType.AIR_FRYER -> R.drawable.ic_dev_fryer
    DeviceType.AIR_CONDITIONER -> R.drawable.ic_dev_ac
    DeviceType.PLUG -> R.drawable.ic_dev_plug
    DeviceType.RANGE_EXTENDER -> R.drawable.ic_dev_extender
    DeviceType.TV -> R.drawable.ic_dev_tv
    DeviceType.OTHER -> R.drawable.ic_dev_other
}

@Composable
fun DeviceType.iconPainter(): Painter = painterResource(iconRes())

@DrawableRes
fun roomIconRes(roomName: String): Int {
    val normalized = roomName.trim().lowercase(Locale("tr"))
    return when {
        normalized.contains("salon") || normalized.contains("oturma") -> R.drawable.ic_room_salon
        normalized.contains("mutfak") -> R.drawable.ic_room_mutfak
        normalized.contains("yatak") -> R.drawable.ic_room_yatak_odasi
        normalized.contains("çocuk") || normalized.contains("cocuk") -> R.drawable.ic_room_cocuk_odasi
        normalized.contains("banyo") || normalized.contains("tuvalet") -> R.drawable.ic_room_banyo
        else -> R.drawable.ic_room_default
    }
}
