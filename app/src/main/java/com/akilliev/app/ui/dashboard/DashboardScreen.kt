package com.akilliev.app.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akilliev.app.R
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceState
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.Scene
import com.akilliev.app.ui.iconPainter
import com.akilliev.app.ui.roomIconRes
import com.akilliev.app.ui.scenes.vector

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    devices: List<Device>,
    states: Map<String, DeviceState>,
    scenes: List<Scene>,
    onRunScene: (Scene) -> Unit,
    onOpen: (Device) -> Unit,
    onToggle: (Device, Boolean) -> Unit,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTemperature: () -> Unit = {},
    onOpenEnergy: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
) {
    var refreshRotationTarget by remember { mutableFloatStateOf(0f) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshRotationTarget,
        animationSpec = tween(durationMillis = 550),
        label = "refresh_spin",
    )

    Scaffold(
        modifier = Modifier.padding(bottom = contentPadding.calculateBottomPadding()),
        topBar = {
            TopAppBar(
                title = { Text("Akıllı Cetinkaya", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenTemperature) {
                        Icon(Icons.Filled.DeviceThermostat, contentDescription = "Oda sıcaklığı")
                    }
                    IconButton(onClick = onOpenEnergy) {
                        Icon(Icons.Filled.ElectricBolt, contentDescription = "Enerji takibi")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ayarlar")
                    }
                    IconButton(onClick = {
                        refreshRotationTarget += 360f
                        onRefresh()
                    }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Yenile",
                            modifier = Modifier.graphicsLayer { rotationZ = refreshRotation },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, "Cihaz ekle") }
        },
    ) { padding ->
        if (devices.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.illus_empty_home),
                        contentDescription = "Henüz cihaz yok",
                        modifier = Modifier.size(width = 220.dp, height = 180.dp),
                    )
                    Text(
                        "Henüz cihaz yok",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Sağ alttaki + düğmesiyle yerel ağı tara\nya da cihazını elle ekle.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Scaffold
        }

        val byRoom = devices.groupBy { it.room }.toSortedMap()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (scenes.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    QuickScenesRow(scenes = scenes, onRunScene = onRunScene)
                }
            }

            byRoom.forEach { (room, list) ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    RoomHeader(roomName = room, deviceCount = list.size)
                }
                items(list, key = { it.id }) { d ->
                    DeviceCard(d, states[d.id], onClick = { onOpen(d) }, onToggle = { onToggle(d, it) })
                }
            }
        }
    }
}

@Composable
private fun QuickScenesRow(
    scenes: List<Scene>,
    onRunScene: (Scene) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Hızlı Sahneler",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(scenes, key = { it.id }) { scene ->
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.95f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "scene_scale",
                )
                Card(
                    modifier = Modifier
                        .width(172.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clickable(interactionSource = interaction, indication = null) { onRunScene(scene) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                            shape = CircleShape,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    scene.icon.vector(),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                scene.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${scene.actions.size} aksiyon",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomHeader(roomName: String, deviceCount: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(30.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(roomIconRes(roomName)),
                    contentDescription = roomName,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            roomName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$deviceCount cihaz",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DeviceCard(
    device: Device,
    state: DeviceState?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val on = state?.power == true
    val online = state == null || state.online

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "card_press_scale",
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (online) 1f else 0.56f,
        animationSpec = tween(250),
        label = "card_online_alpha",
    )
    val containerColor by animateColorAsState(
        targetValue = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(260),
        label = "card_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        animationSpec = tween(260),
        label = "card_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(260),
        label = "card_icon_tint",
    )
    val glowElevation by animateDpAsState(
        targetValue = if (on) 10.dp else 0.dp,
        animationSpec = tween(260),
        label = "card_glow",
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(156.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = cardAlpha
            }
            .shadow(
                elevation = glowElevation,
                shape = RoundedCornerShape(16.dp),
                ambientColor = MaterialTheme.colorScheme.primary,
                spotColor = MaterialTheme.colorScheme.primary,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(Modifier.padding(14.dp).fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = device.type.iconPainter(),
                    contentDescription = device.type.label,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(8.dp).background(
                        when {
                            state?.online == true -> MaterialTheme.colorScheme.secondary
                            device.type == DeviceType.TV -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.error
                        },
                        CircleShape,
                    ),
                )
            }
            Column {
                Text(device.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    summary(device, state),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state?.power != null && device.type != DeviceType.CAMERA && device.type != DeviceType.TV) {
                Switch(checked = on, onCheckedChange = onToggle)
            }
        }
    }
}

private fun summary(device: Device, s: DeviceState?): String = when {
    s == null -> "Yükleniyor…"
    s.error != null -> s.error
    device.type == DeviceType.AIR_PURIFIER && s.pm25 != null -> "PM2.5: ${s.pm25}"
    device.type == DeviceType.VACUUM && s.battery != null -> "Pil %${s.battery}"
    device.type == DeviceType.AIR_CONDITIONER && s.currentTemperature != null -> "Oda ${s.currentTemperature}°C"
    device.type == DeviceType.PLUG && s.powerWatts != null -> "${s.powerWatts} W"
    s.statusText != null -> s.statusText
    else -> if (s.online) "Çevrimiçi" else "Çevrimdışı"
}
