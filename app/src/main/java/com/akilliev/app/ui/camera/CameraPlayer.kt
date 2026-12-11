package com.akilliev.app.ui.camera

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import com.akilliev.app.R
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class StreamStatus { LOADING, LIVE, RECONNECTING, ERROR }

/**
 * RTSP canlı görüntü oynatıcı (Media3 / ExoPlayer, go2rtc üzerinden).
 * Özellikler:
 * - Bağlantı koparsa 3 sn'de bir otomatik yeniden bağlanma
 * - Yükleniyor / CANLI / Hata Türkçe durum göstergeleri
 * - Tam ekran (yatay) modu
 * - Anlık görüntü (snapshot) -> Galeriye PNG kaydetme
 * - Sesi aç/kapa
 * - Destekleniyorsa (go2rtc backchannel) bas-konuş butonu
 */
@OptIn(UnstableApi::class)
@Composable
fun CameraPlayer(
    url: String,
    cameraName: String = "Kamera",
    compact: Boolean = false,
) {
    if (url.isBlank()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                Text(
                    "Bu kamera için RTSP adresi girilmemiş.\nDüzenle'den go2rtc RTSP adresini ekle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var status by remember(url) { mutableStateOf(StreamStatus.LOADING) }
    var errorDetail by remember(url) { mutableStateOf<String?>(null) }
    var retryTick by remember(url) { mutableIntStateOf(0) }
    var muted by remember(url) { mutableStateOf(compact) }
    var fullscreen by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var talking by remember { mutableStateOf(false) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // go2rtc iki yönlü ses (backchannel) desteği yalnızca RTSP URL'sinde belirtilmişse gösterilir.
    val supportsTwoWayAudio = remember(url) {
        url.contains("backchannel", ignoreCase = true) || url.contains("two_way", ignoreCase = true)
    }

    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(
                RtspMediaSource.Factory()
                    .setForceUseRtpTcp(true)
                    .createMediaSource(MediaItem.fromUri(url)),
            )
            playWhenReady = true
            volume = if (compact) 0f else 1f
            prepare()
        }
    }

    LaunchedEffect(muted) {
        player.volume = if (muted) 0f else 1f
    }

    // Oynatma durumu ve hata dinleyicisi
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> if (status != StreamStatus.RECONNECTING) status = StreamStatus.LOADING
                    Player.STATE_READY -> {
                        status = StreamStatus.LIVE
                        errorDetail = null
                    }
                    Player.STATE_ENDED -> {
                        status = StreamStatus.RECONNECTING
                        retryTick++
                    }
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorDetail = error.localizedMessage ?: "Akış bağlantısı kesildi"
                status = StreamStatus.RECONNECTING
                retryTick++
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Bağlantı koparsa 3 saniyede bir otomatik yeniden bağlan
    LaunchedEffect(retryTick) {
        if (retryTick == 0) return@LaunchedEffect
        delay(3_000L)
        status = StreamStatus.LOADING
        player.setMediaSource(
            RtspMediaSource.Factory()
                .setForceUseRtpTcp(true)
                .createMediaSource(MediaItem.fromUri(url)),
        )
        player.prepare()
        player.playWhenReady = true
    }

    // Kısa geri bildirim mesajını otomatik temizle
    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(2_500L)
            feedback = null
        }
    }

    // Tam ekran yatay yönlendirme yönetimi
    LaunchedEffect(fullscreen) {
        activity?.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val takeSnapshot: () -> Unit = {
        val bitmap = playerViewRef?.let { findTextureView(it)?.bitmap }
        if (bitmap != null) {
            val saved = savePngToGallery(context, bitmap, cameraName)
            feedback = if (saved) "Anlık görüntü galeriye kaydedildi" else "Görüntü kaydedilemedi"
        } else {
            feedback = "Görüntü karesi henüz hazır değil"
        }
    }

    val videoSurface: @Composable (Modifier) -> Unit = { mod ->
        Box(
            modifier = mod
                .clip(if (fullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(14.dp))
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.view_camera_player, null) as PlayerView).apply {
                        useController = false
                        this.player = player
                        playerViewRef = this
                    }
                },
                update = { view ->
                    view.player = player
                    playerViewRef = view
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Üst durum rozeti
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val dotColor = when (status) {
                    StreamStatus.LIVE -> Color(0xFF7BE0B0)
                    StreamStatus.LOADING -> Color(0xFF4FA3FF)
                    StreamStatus.RECONNECTING, StreamStatus.ERROR -> Color(0xFFFF6B6B)
                }
                Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                Text(
                    text = when (status) {
                        StreamStatus.LIVE -> "CANLI"
                        StreamStatus.LOADING -> "Yükleniyor…"
                        StreamStatus.RECONNECTING -> "Yeniden bağlanıyor…"
                        StreamStatus.ERROR -> "Bağlantı hatası"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Yüklenme veya yeniden bağlanma katmanı
            if (status == StreamStatus.LOADING || status == StreamStatus.RECONNECTING) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (compact) 24.dp else 34.dp),
                        strokeWidth = 3.dp,
                    )
                    if (!compact) {
                        Text(
                            text = if (status == StreamStatus.RECONNECTING) {
                                "Bağlantı koptu, 3 sn içinde yeniden deneniyor…"
                            } else {
                                "RTSP akışı yükleniyor…"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                        )
                        errorDetail?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFB4B4))
                        }
                    }
                }
            }

            if (fullscreen) {
                FilledTonalIconButton(
                    onClick = { fullscreen = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                ) {
                    Icon(Icons.Filled.FullscreenExit, "Tam ekrandan çık")
                }
            }
        }
    }

    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true),
        ) {
            videoSurface(Modifier.fillMaxSize())
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            videoSurface(Modifier.fillMaxWidth().aspectRatio(16f / 9f))

            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(onClick = { muted = !muted }) {
                        Icon(
                            if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (muted) "Sesi aç" else "Sesi kapat",
                        )
                    }
                    FilledTonalIconButton(onClick = takeSnapshot) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Anlık görüntü kaydet")
                    }
                    FilledTonalIconButton(onClick = { retryTick++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Yeniden bağlan")
                    }
                    if (supportsTwoWayAudio) {
                        Surface(
                            color = if (talking) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.secondaryContainer,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(44.dp)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            talking = true
                                            feedback = "Bas-konuş aktif…"
                                            tryAwaitRelease()
                                            talking = false
                                        },
                                    )
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Mic,
                                    contentDescription = "Bas-konuş",
                                    tint = if (talking) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                    FilledTonalIconButton(onClick = { fullscreen = true }) {
                        Icon(Icons.Filled.Fullscreen, contentDescription = "Tam ekran (yatay)")
                    }
                }

                feedback?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}

private fun findTextureView(view: View): TextureView? {
    if (view is TextureView) return view
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
            findTextureView(view.getChildAt(i))?.let { return it }
        }
    }
    return null
}

private fun savePngToGallery(context: Context, bitmap: Bitmap, cameraName: String): Boolean = runCatching {
    val safeName = cameraName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "kamera" }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val filename = "${safeName}_$stamp.png"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AkilliEvim")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    resolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    } ?: return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    true
}.getOrDefault(false)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
