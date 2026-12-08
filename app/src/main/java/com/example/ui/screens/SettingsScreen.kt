package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.AyraAssistantController
import com.example.core.security.SecureKeyStorage
import com.example.data.local.ConversationEntity
import com.example.data.local.MemoryFactEntity
import com.example.device.AyraAccessibilityService
import com.example.domain.model.AyraSettings
import com.example.domain.model.FemaleVoiceOption
import com.example.domain.model.OpenRouterModelOption
import com.example.domain.model.VoiceLanguage
import com.example.domain.model.VoiceProviderType
import com.example.service.AyraFloatingOrbService
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusReadyGreen
import com.example.ui.theme.SurfaceCardDark
import com.example.ui.theme.SurfaceElevatedDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoicePlaybackStatus
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    controller: AyraAssistantController,
    settings: AyraSettings,
    availableModels: List<OpenRouterModelOption>,
    cartesiaVoices: List<FemaleVoiceOption>,
    elevenVoices: List<FemaleVoiceOption>,
    voiceStatus: VoicePlaybackStatus,
    conversations: List<ConversationEntity>,
    memoryFacts: List<MemoryFactEntity>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    // API Key edit states (seeded with real stored keys from Encrypted Keystore)
    var openRouterKey by remember {
        mutableStateOf(controller.keyStorage.getApiKey(SecureKeyStorage.KEY_OPENROUTER))
    }
    var cartesiaKey by remember {
        mutableStateOf(controller.keyStorage.getApiKey(SecureKeyStorage.KEY_CARTESIA))
    }
    var elevenKey by remember {
        mutableStateOf(controller.keyStorage.getApiKey(SecureKeyStorage.KEY_ELEVENLABS))
    }

    var openRouterFeedback by remember { mutableStateOf<String?>(null) }
    var cartesiaFeedback by remember { mutableStateOf<String?>(null) }
    var elevenFeedback by remember { mutableStateOf<String?>(null) }
    var testingProvider by remember { mutableStateOf<String?>(null) }

    var customModelId by remember { mutableStateOf(settings.openRouterModel) }
    var customCartesiaVoiceId by remember { mutableStateOf(settings.cartesiaVoiceId) }
    var customElevenVoiceId by remember { mutableStateOf(settings.elevenLabsVoiceId) }

    var showClearHistoryDialog by remember { mutableStateOf(false) }

    // Live Android Permission & Service statuses (refreshed on resume!)
    var hasMicPerm by remember { mutableStateOf(checkMicPermission(context)) }
    var hasOverlayPerm by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotifPerm by remember { mutableStateOf(checkNotifPermission(context)) }
    var accessibilityEnabled by remember { mutableStateOf(AyraAccessibilityService.isEnabled(context)) }
    var batteryOptIgnored by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var orbServiceRunning by remember { mutableStateOf(AyraFloatingOrbService.isRunning) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPerm = checkMicPermission(context)
                hasOverlayPerm = Settings.canDrawOverlays(context)
                hasNotifPerm = checkNotifPermission(context)
                accessibilityEnabled = AyraAccessibilityService.isEnabled(context)
                batteryOptIgnored = isIgnoringBatteryOptimizations(context)
                orbServiceRunning = AyraFloatingOrbService.isRunning
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasMicPerm = granted }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPerm = granted }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(DeepNavyBg, MidnightNavy, DeepNavyBg)))
            .statusBarsPadding()
    ) {
        // Header
        Surface(
            color = SurfaceCardDark.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, OutlineGlow.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "AYRA AI কন্ট্রোল সেন্টার",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "API সংযোগ, ফিমেল ভয়েস ইঞ্জিন, পারমিশন এবং সিস্টেম সেটিংস",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            // 1. API CONNECT OVERVIEW
            item {
                SettingsCard(title = "১. API Connect ওভারভিউ", icon = Icons.Rounded.Api) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProviderStatusBadge("OpenRouter", settings.openRouterConnected, Modifier.weight(1f))
                        ProviderStatusBadge("Cartesia", settings.cartesiaConnected, Modifier.weight(1f))
                        ProviderStatusBadge("ElevenLabs", settings.elevenLabsConnected, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "সব API Key Android Keystore (AES-256 GCM) দ্বারা এনক্রিপ্ট করে ডিভাইসে সুরক্ষিত রাখা হয়।",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted
                    )
                }
            }

            // 2. OPENROUTER SETTINGS (MAIN AI BRAIN)
            item {
                SettingsCard(title = "২. OpenRouter Settings (Main AI Brain)", icon = Icons.Rounded.Memory) {
                    ApiKeyInputField(
                        label = "OpenRouter API Key",
                        value = openRouterKey,
                        onValueChange = { openRouterKey = it },
                        testTag = "openrouter_key_input"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    testingProvider = "openrouter"
                                    val res = controller.saveAndTestOpenRouter(openRouterKey)
                                    openRouterFeedback = res.message
                                    testingProvider = null
                                }
                            },
                            enabled = testingProvider != "openrouter",
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier.weight(1f).testTag("openrouter_test_btn")
                        ) {
                            if (testingProvider == "openrouter") {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("Save & Test")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    controller.disconnectOpenRouter()
                                    openRouterKey = ""
                                    openRouterFeedback = "OpenRouter ডিসকানেক্ট করা হয়েছে।"
                                }
                            },
                            border = BorderStroke(1.dp, StatusErrorRed.copy(alpha = 0.6f))
                        ) {
                            Text("Disconnect", color = StatusErrorRed)
                        }
                    }

                    openRouterFeedback?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = it, style = MaterialTheme.typography.labelMedium, color = NeonCyan)
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    ModelSelectorDropdown(
                        selectedModel = settings.openRouterModel,
                        models = availableModels,
                        onSelectModel = { modelId ->
                            customModelId = modelId
                            scope.launch { controller.settingsStore.setOpenRouterModel(modelId) }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customModelId,
                            onValueChange = { customModelId = it },
                            label = { Text("Custom Model ID") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    controller.settingsStore.setOpenRouterModel(customModelId.trim())
                                    openRouterFeedback = "মডেল পরিবর্তন: ${customModelId.trim()}"
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                        ) {
                            Text("Apply")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "সর্বশেষ Token Usage: ${settings.lastTokenUsage}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }

            // 3. CARTESIA SETTINGS (PRIMARY VOICE ENGINE)
            item {
                SettingsCard(title = "৩. Cartesia AI Settings (Primary Voice)", icon = Icons.Rounded.RecordVoiceOver) {
                    ApiKeyInputField(
                        label = "Cartesia API Key",
                        value = cartesiaKey,
                        onValueChange = { cartesiaKey = it },
                        testTag = "cartesia_key_input"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    testingProvider = "cartesia"
                                    val res = controller.saveAndTestCartesia(cartesiaKey)
                                    cartesiaFeedback = res.message
                                    testingProvider = null
                                }
                            },
                            enabled = testingProvider != "cartesia",
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier.weight(1f).testTag("cartesia_test_btn")
                        ) {
                            Text("Save & Connect")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    cartesiaFeedback = controller.previewVoice(
                                        VoiceProviderType.CARTESIA,
                                        settings.cartesiaVoiceId
                                    )
                                }
                            },
                            border = BorderStroke(1.dp, NeonCyan)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Preview", color = NeonCyan)
                        }
                    }
                    cartesiaFeedback?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = it, style = MaterialTheme.typography.labelMedium, color = NeonCyan)
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    FemaleVoiceDropdown(
                        label = "Cartesia Female Voice",
                        selectedId = settings.cartesiaVoiceId,
                        options = cartesiaVoices,
                        onSelect = { opt ->
                            customCartesiaVoiceId = opt.id
                            scope.launch { controller.settingsStore.setCartesiaVoiceId(opt.id) }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customCartesiaVoiceId,
                            onValueChange = { customCartesiaVoiceId = it },
                            label = { Text("Voice / Cloned Voice ID") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    controller.settingsStore.setCartesiaVoiceId(customCartesiaVoiceId.trim())
                                    cartesiaFeedback = "Cartesia Voice ID সংরক্ষিত।"
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                        ) { Text("Save ID") }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "দ্রষ্টব্য: Voice Cloning শুধু নিজের বা যথাযথ অনুমতিপ্রাপ্ত কণ্ঠের Voice ID দিয়েই ব্যবহার করবেন।",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted
                    )
                }
            }

            // 4. ELEVENLABS SETTINGS (BACKUP VOICE ENGINE)
            item {
                SettingsCard(title = "৪. ElevenLabs Settings (Backup Voice)", icon = Icons.Rounded.GraphicEq) {
                    ApiKeyInputField(
                        label = "ElevenLabs API Key",
                        value = elevenKey,
                        onValueChange = { elevenKey = it },
                        testTag = "eleven_key_input"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    testingProvider = "eleven"
                                    val res = controller.saveAndTestElevenLabs(elevenKey)
                                    elevenFeedback = res.message
                                    testingProvider = null
                                }
                            },
                            enabled = testingProvider != "eleven",
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                            modifier = Modifier.weight(1f).testTag("eleven_test_btn")
                        ) {
                            Text("Save & Connect")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    elevenFeedback = controller.previewVoice(
                                        VoiceProviderType.ELEVENLABS,
                                        settings.elevenLabsVoiceId
                                    )
                                }
                            },
                            border = BorderStroke(1.dp, NeonCyan)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Preview", color = NeonCyan)
                        }
                    }
                    elevenFeedback?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = it, style = MaterialTheme.typography.labelMedium, color = NeonCyan)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FemaleVoiceDropdown(
                        label = "ElevenLabs Female Voice",
                        selectedId = settings.elevenLabsVoiceId,
                        options = elevenVoices,
                        onSelect = { opt ->
                            customElevenVoiceId = opt.id
                            scope.launch { controller.settingsStore.setElevenLabsVoiceId(opt.id) }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customElevenVoiceId,
                            onValueChange = { customElevenVoiceId = it },
                            label = { Text("ElevenLabs Voice ID") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    controller.settingsStore.setElevenLabsVoiceId(customElevenVoiceId.trim())
                                    elevenFeedback = "ElevenLabs Voice ID সংরক্ষিত।"
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                        ) { Text("Save ID") }
                    }
                }
            }

            // 5-9. FEMALE VOICE SETTINGS, RANDOM MODE, SPEED, VOLUME, LANGUAGE
            item {
                SettingsCard(title = "৫–৯. Female Voice ও Failover নিয়ন্ত্রণ", icon = Icons.Rounded.RecordVoiceOver) {
                    Text(
                        text = "অটো ফেইলওভার প্রায়োরিটি: ১. Cartesia → ২. ElevenLabs → ৩. Android Female TTS",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonCyan
                    )
                    Text(
                        text = "সক্রিয় ভয়েস ইঞ্জিন: ${voiceStatus.activeProvider.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    voiceStatus.failoverNotice?.let {
                        Text(text = it, style = MaterialTheme.typography.labelMedium, color = NeonPurple)
                    }
                    if (!voiceStatus.localFemaleVoiceAvailable) {
                        Text(
                            text = voiceStatus.localFemaleVoiceNotice ?: "ডিভাইসে Local Female Voice পাওয়া যায়নি।",
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusErrorRed
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                controller.previewVoice(VoiceProviderType.LOCAL_ANDROID, "")
                            }
                        },
                        border = BorderStroke(1.dp, OutlineGlow)
                    ) {
                        Text("Local Female TTS টেস্ট করুন", color = TextPrimary)
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = OutlineGlow)

                    SettingSwitchRow(
                        title = "৬. Random Female Voice Mode",
                        subtitle = "অনুমোদিত Female Voice থেকে প্রতিবার স্বয়ংক্রিয় পরিবর্তন (Male কখনোই নয়)",
                        checked = settings.randomFemaleVoice,
                        onCheckedChange = { scope.launch { controller.settingsStore.setRandomFemaleVoice(it) } }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "৭. Voice Speed: ${String.format("%.2fx", settings.voiceSpeed)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Slider(
                        value = settings.voiceSpeed,
                        onValueChange = { scope.launch { controller.settingsStore.setVoiceSpeed(it) } },
                        valueRange = 0.7f..1.4f,
                        colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonPurple)
                    )

                    Text(
                        text = "৮. Voice Volume: ${(settings.voiceVolume * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Slider(
                        value = settings.voiceVolume,
                        onValueChange = { scope.launch { controller.settingsStore.setVoiceVolume(it) } },
                        valueRange = 0.1f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = ElectricBlue)
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "৯. Voice Language",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceLanguage.entries.forEach { lang ->
                            val selected = settings.voiceLanguage == lang
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) ElectricBlue.copy(alpha = 0.25f) else MidnightNavy,
                                border = BorderStroke(1.dp, if (selected) NeonCyan else OutlineGlow),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        scope.launch { controller.settingsStore.setVoiceLanguage(lang) }
                                    }
                            ) {
                                Text(
                                    text = lang.labelBn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) NeonCyan else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 10-15. FLOATING ORB, PERMISSIONS & SERVICES
            item {
                SettingsCard(title = "১০–১৫. Floating Orb, পারমিশন ও সার্ভিস", icon = Icons.Rounded.Layers) {
                    SettingSwitchRow(
                        title = "১০. Floating Orb ON/OFF",
                        subtitle = "অ্যাপ থেকে বের হলে স্ক্রিনে লাইভ AYRA AI Floating Orb দেখাবে",
                        checked = settings.floatingOrbEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !Settings.canDrawOverlays(context)) {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            } else {
                                controller.setFloatingOrbEnabled(enable)
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OutlineGlow)

                    PermissionStatusRow(
                        icon = Icons.Rounded.Mic,
                        title = "১১. Microphone Permission",
                        granted = hasMicPerm,
                        actionLabel = "অনুমতি দিন",
                        onAction = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    )
                    PermissionStatusRow(
                        icon = Icons.Rounded.Layers,
                        title = "১২. Overlay Permission (Draw Over Apps)",
                        granted = hasOverlayPerm,
                        actionLabel = "Settings খুলুন",
                        onAction = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    )
                    PermissionStatusRow(
                        icon = Icons.Rounded.Notifications,
                        title = "১৩. Notification Permission",
                        granted = hasNotifPerm,
                        actionLabel = "অনুমতি দিন",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                    PermissionStatusRow(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "১৪. Accessibility Service Status",
                        granted = accessibilityEnabled,
                        actionLabel = "Accessibility খুলুন",
                        onAction = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "১৫. Background Service Status",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (orbServiceRunning) "সক্রিয়" else "বন্ধ (পাওয়ার সেভিং)",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (orbServiceRunning) StatusReadyGreen else TextMuted
                        )
                    }
                }
            }

            // 16-18. AI MEMORY, HISTORY, PRIVACY
            item {
                SettingsCard(title = "১৬–১৮. AI Memory, ইতিহাস ও প্রাইভেসি", icon = Icons.Rounded.Security) {
                    SettingSwitchRow(
                        title = "১৬. AI Memory ON/OFF",
                        subtitle = "সঞ্চিত তথ্য: ${memoryFacts.size}টি (${if (settings.memoryEnabled) "সক্রিয়" else "বন্ধ"})",
                        checked = settings.memoryEnabled,
                        onCheckedChange = { scope.launch { controller.settingsStore.setMemoryEnabled(it) } }
                    )
                    if (memoryFacts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        memoryFacts.take(4).forEach { fact ->
                            Text(
                                text = "• ${fact.factKey}: ${fact.factValue}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        TextButton(onClick = { scope.launch { controller.repository.clearAllMemory() } }) {
                            Text("AI Memory মুছুন", color = StatusErrorRed)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OutlineGlow)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "১৭. Conversation History",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "মোট সংরক্ষিত কথোপকথন: ${conversations.size}টি",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted
                            )
                        }
                        OutlinedButton(
                            onClick = { showClearHistoryDialog = true },
                            border = BorderStroke(1.dp, StatusErrorRed.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = StatusErrorRed, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear", color = StatusErrorRed)
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = OutlineGlow)

                    SettingSwitchRow(
                        title = "১৮. Privacy — কথোপকথন সংরক্ষণ",
                        subtitle = "বন্ধ করলে নতুন চ্যাট লোকাল ডাটাবেজে সংরক্ষিত হবে না",
                        checked = settings.saveConversationHistory,
                        onCheckedChange = { scope.launch { controller.settingsStore.setSaveConversationHistory(it) } }
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = StatusReadyGreen, modifier = Modifier.size(16.dp))
                        Text(
                            text = "API Key এনক্রিপ্টেড লোকাল স্টোরেজে সংরক্ষিত ও গোপনীয়।",
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusReadyGreen
                        )
                    }
                }
            }

            // 19. BATTERY OPTIMIZATION GUIDANCE
            item {
                SettingsCard(title = "১৯. Battery Optimization নির্দেশনা", icon = Icons.Rounded.BatteryChargingFull) {
                    Text(
                        text = if (batteryOptIgnored) {
                            "AYRA AI ব্যাটারি অপ্টিমাইজেশন থেকে মুক্ত রয়েছে (Nokia C30 / Android 11-এ নিরবচ্ছিন্ন Floating Orb-এর জন্য আদর্শ)।"
                        } else {
                            "Nokia C30 ও Android 11-এ Floating Orb চালু রাখলে Battery Optimization 'Unrestricted' করার পরামর্শ দেওয়া হচ্ছে।"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (batteryOptIgnored) StatusReadyGreen else TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        },
                        border = BorderStroke(1.dp, NeonCyan)
                    ) {
                        Text("Battery Optimization Settings খুলুন", color = NeonCyan)
                    }
                }
            }

            // 20. ABOUT AYRA AI
            item {
                SettingsCard(title = "২০. About AYRA AI", icon = Icons.Rounded.Info) {
                    Text(
                        text = "AYRA AI — Smart Personal Female AI Voice Assistant",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "ডেভেলপার: শাহি (Shahi)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeonCyan
                    )
                    Text(
                        text = "সংস্করণ: 1.0 • বাংলা, সিলেটি ও English ভয়েস অ্যাসিস্ট্যান্ট",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = SurfaceCardDark,
            title = { Text("সব ইতিহাস মুছে ফেলবেন?", color = TextPrimary) },
            text = { Text("সকল সংরক্ষিত কথোপকথন চিরতরে মুছে যাবে।", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    controller.clearAllHistory()
                    showClearHistoryDialog = false
                }) { Text("মুছে ফেলুন", color = StatusErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("বাতিল", color = TextSecondary) }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SurfaceCardDark.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, OutlineGlow.copy(alpha = 0.8f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ProviderStatusBadge(name: String, connected: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MidnightNavy,
        border = BorderStroke(1.dp, if (connected) StatusReadyGreen else OutlineGlow)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (connected) StatusReadyGreen else TextMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = if (connected) StatusReadyGreen else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ApiKeyInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = "Key দেখান/লুকান",
                    tint = TextSecondary
                )
            }
        },
        colors = darkFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun ModelSelectorDropdown(
    selectedModel: String,
    models: List<OpenRouterModelOption>,
    onSelectModel: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            border = BorderStroke(1.dp, OutlineGlow),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "মডেল: $selectedModel",
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(SurfaceElevatedDark)
        ) {
            models.forEach { m ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(m.name, color = TextPrimary)
                            Text(m.id, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        }
                    },
                    onClick = {
                        onSelectModel(m.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun FemaleVoiceDropdown(
    label: String,
    selectedId: String,
    options: List<FemaleVoiceOption>,
    onSelect: (FemaleVoiceOption) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val activeName = options.find { it.id == selectedId }?.name ?: selectedId
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            border = BorderStroke(1.dp, OutlineGlow),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "$label: $activeName",
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(SurfaceElevatedDark)
        ) {
            options.forEach { opt ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(opt.name, color = TextPrimary)
                            Text(opt.description, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        }
                    },
                    onClick = {
                        onSelect(opt)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelMedium, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DeepNavyBg,
                checkedTrackColor = NeonCyan,
                uncheckedTrackColor = SurfaceElevatedDark
            )
        )
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) StatusReadyGreen else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Text(
                    text = if (granted) "অনুমোদিত" else "অনুমতি প্রয়োজন",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) StatusReadyGreen else StatusErrorRed
                )
            }
        }
        if (!granted) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = NeonCyan)
            }
        }
    }
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeonCyan,
    unfocusedBorderColor = OutlineGlow,
    focusedContainerColor = MidnightNavy,
    unfocusedContainerColor = MidnightNavy,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = NeonCyan,
    unfocusedLabelColor = TextMuted
)

private fun checkMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun checkNotifPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
