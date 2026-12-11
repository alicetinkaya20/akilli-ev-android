package com.akilliev.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceType
import com.akilliev.app.ui.HomeViewModel
import com.akilliev.app.ui.add.AddDeviceScreen
import com.akilliev.app.ui.camera.CamerasGridScreen
import com.akilliev.app.ui.dashboard.DashboardScreen
import com.akilliev.app.ui.device.DeviceDetailScreen
import com.akilliev.app.ui.energy.EnergyScreen
import com.akilliev.app.ui.rules.RuleEditScreen
import com.akilliev.app.ui.rules.RulesScreen
import com.akilliev.app.ui.scenes.SceneEditScreen
import com.akilliev.app.ui.scenes.ScenesScreen
import com.akilliev.app.ui.settings.SettingsScreen
import com.akilliev.app.ui.temperature.TemperatureScreen
import com.akilliev.app.ui.theme.AkilliEvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shortcutSceneIcon = if (intent?.action == "com.akilliev.app.SHORTCUT_SCENE") {
            intent.getStringExtra("scene_icon")
        } else null

        setContent {
            val vm: HomeViewModel = viewModel()
            val appSettings by vm.appSettings.collectAsStateWithLifecycle()

            AkilliEvTheme(themeMode = appSettings.themeMode) {
                val devices by vm.devices.collectAsStateWithLifecycle()
                val states by vm.states.collectAsStateWithLifecycle()
                val scenes by vm.scenes.collectAsStateWithLifecycle()
                val rules by vm.rules.collectAsStateWithLifecycle()
                val tempSamples by vm.temperatureSamples.collectAsStateWithLifecycle()
                val energySamples by vm.energySamples.collectAsStateWithLifecycle()
                val snackbarMessage by vm.snackbarMessage.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                LaunchedEffect(shortcutSceneIcon) {
                    if (!shortcutSceneIcon.isNullOrBlank()) {
                        vm.runSceneByIcon(shortcutSceneIcon)
                    }
                }

                LaunchedEffect(snackbarMessage) {
                    snackbarMessage?.let { msg ->
                        snackbarHostState.showSnackbar(msg)
                        vm.clearMessage()
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                LaunchedEffect(lifecycleOwner) {
                    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        vm.pollWhileForeground()
                    }
                }

                var screen by rememberSaveable { mutableStateOf("home") }
                val isTopTab = screen in setOf("home", "scenes", "rules", "cameras")
                BackHandler(enabled = screen != "home") {
                    screen = when {
                        screen.startsWith("scene_edit") -> "scenes"
                        screen.startsWith("rule_edit") -> "rules"
                        else -> "home"
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (isTopTab) {
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                NavigationBarItem(
                                    selected = screen == "home",
                                    onClick = { screen = "home" },
                                    icon = { Icon(Icons.Filled.Home, "Ev") },
                                    label = { Text("Ev") },
                                )
                                NavigationBarItem(
                                    selected = screen == "scenes",
                                    onClick = { screen = "scenes" },
                                    icon = { Icon(Icons.Filled.AutoAwesome, "Sahneler") },
                                    label = { Text("Sahneler") },
                                )
                                NavigationBarItem(
                                    selected = screen == "rules",
                                    onClick = { screen = "rules" },
                                    icon = { Icon(Icons.Filled.Bolt, "Kurallar") },
                                    label = { Text("Kurallar") },
                                )
                                NavigationBarItem(
                                    selected = screen == "cameras",
                                    onClick = { screen = "cameras" },
                                    icon = { Icon(Icons.Filled.Videocam, "Kameralar") },
                                    label = { Text("Kameralar") },
                                )
                            }
                        }
                    },
                ) { outerPadding ->
                    Box(Modifier.fillMaxSize()) {
                        when {
                            screen == "home" -> DashboardScreen(
                                devices = devices,
                                states = states,
                                scenes = scenes,
                                onRunScene = vm::runScene,
                                onOpen = { screen = "device:${it.id}" },
                                onToggle = { d, on -> vm.send(d, DeviceCommand.SetPower(on)) },
                                onAdd = { screen = "add" },
                                onRefresh = vm::refreshAll,
                                onOpenTemperature = { screen = "temperature" },
                                onOpenEnergy = { screen = "energy" },
                                onOpenSettings = { screen = "settings" },
                                contentPadding = outerPadding,
                            )

                            screen == "temperature" -> TemperatureScreen(
                                samples = tempSamples,
                                settings = appSettings,
                                devices = devices,
                                onUpdateSettings = vm::updateSettings,
                                onToggleNightTracking = vm::toggleNightTracking,
                                onBack = { screen = "home" },
                            )

                            screen == "energy" -> EnergyScreen(
                                samples = energySamples,
                                settings = appSettings,
                                onUpdateUnitPrice = { p -> vm.updateSettings { it.copy(electricityPriceTlPerKwh = p) } },
                                onBack = { screen = "home" },
                            )

                            screen == "settings" -> SettingsScreen(
                                settings = appSettings,
                                scenes = scenes,
                                onUpdateSettings = vm::updateSettings,
                                onExportBackup = vm::exportBackup,
                                onImportBackup = vm::importBackup,
                                onBack = { screen = "home" },
                            )

                            screen == "scenes" -> ScenesScreen(
                                scenes = scenes,
                                devices = devices,
                                onRun = vm::runScene,
                                onAdd = { screen = "scene_edit" },
                                onAddTemplate = { tpl -> vm.saveScene(tpl) },
                                onEdit = { screen = "scene_edit:${it.id}" },
                                onDelete = vm::deleteScene,
                                contentPadding = outerPadding,
                            )

                            screen.startsWith("scene_edit") -> SceneEditScreen(
                                devices = devices,
                                editing = scenes.firstOrNull { it.id == screen.removePrefix("scene_edit:") },
                                onSave = { s ->
                                    vm.saveScene(s)
                                    screen = "scenes"
                                },
                                onBack = { screen = "scenes" },
                            )

                            screen == "rules" -> RulesScreen(
                                rules = rules,
                                devices = devices,
                                onToggle = vm::toggleRule,
                                onAdd = { screen = "rule_edit" },
                                onEdit = { screen = "rule_edit:${it.id}" },
                                onDelete = vm::deleteRule,
                                contentPadding = outerPadding,
                            )

                            screen.startsWith("rule_edit") -> RuleEditScreen(
                                devices = devices,
                                editing = rules.firstOrNull { it.id == screen.removePrefix("rule_edit:") },
                                onSave = { r ->
                                    vm.saveRule(r)
                                    screen = "rules"
                                },
                                onBack = { screen = "rules" },
                            )

                            screen == "cameras" -> CamerasGridScreen(
                                cameras = devices.filter { it.type == DeviceType.CAMERA },
                                onOpenCamera = { screen = "device:${it.id}" },
                                onAddCamera = { screen = "add" },
                                contentPadding = outerPadding,
                            )

                            screen.startsWith("add") -> AddDeviceScreen(
                                vm = vm,
                                editing = devices.firstOrNull { it.id == screen.removePrefix("add:") },
                                onDone = { screen = "home" },
                            )

                            screen.startsWith("device:") -> {
                                val device = devices.firstOrNull { it.id == screen.removePrefix("device:") }
                                if (device == null) screen = "home"
                                else DeviceDetailScreen(
                                    device = device,
                                    state = states[device.id],
                                    onCommand = { vm.send(device, it) },
                                    onEdit = { screen = "add:${device.id}" },
                                    onDelete = { vm.delete(device); screen = "home" },
                                    onBack = { screen = "home" },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
