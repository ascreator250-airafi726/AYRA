package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.ui.components.AyraBottomNavigationBar
import com.example.ui.components.AyraTab
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MessageScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AyraTheme
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SurfaceCardDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var controller: AyraAssistantController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        controller = (application as AyraApplication).controller

        setContent {
            AyraTheme {
                AyraMainRoot(controller = controller)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        controller.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        controller.onAppBackgrounded()
    }
}

@Composable
private fun AyraMainRoot(controller: AyraAssistantController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AyraTab.VOICE) }

    val settings by controller.settings.collectAsState()
    val aiStatus by controller.aiStatus.collectAsState()
    val lipSyncState by controller.lipSyncState.collectAsState()
    val micRms by controller.micRms.collectAsState()
    val partialTranscript by controller.partialTranscript.collectAsState()
    val liveCaption by controller.liveCaption.collectAsState()
    val statusBanner by controller.statusBanner.collectAsState()
    val messages by controller.messages.collectAsState()
    val conversations by controller.conversations.collectAsState()
    val activeConvId by controller.activeConversationId.collectAsState()
    val isTyping by controller.isTyping.collectAsState()
    val pendingConfirmation by controller.pendingConfirmation.collectAsState()
    val availableModels by controller.availableModels.collectAsState()
    val cartesiaVoices by controller.cartesiaVoices.collectAsState()
    val elevenVoices by controller.elevenVoices.collectAsState()
    val voiceStatus by controller.voiceStatus.collectAsState()
    val memoryFacts by controller.memoryFacts.collectAsState()

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            currentTab = AyraTab.VOICE
            controller.startOrToggleVoiceSession(continuous = true)
        }
    }

    fun triggerVoiceWithPermissionCheck() {
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            controller.startOrToggleVoiceSession(continuous = true)
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Back handler on secondary tabs returns smoothly to the Voice Home Screen
    BackHandler(enabled = currentTab != AyraTab.VOICE) {
        currentTab = AyraTab.VOICE
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DeepNavyBg,
        bottomBar = {
            AyraBottomNavigationBar(
                currentTab = currentTab,
                onSelectTab = { selected ->
                    currentTab = selected
                    if (selected == AyraTab.VOICE && aiStatus.name == "OFFLINE") {
                        // Keep status truthful
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            when (currentTab) {
                AyraTab.VOICE -> HomeScreen(
                    aiStatus = aiStatus,
                    powerEnabled = settings.powerEnabled,
                    lipSyncState = lipSyncState,
                    micRms = micRms,
                    partialTranscript = partialTranscript,
                    liveCaption = liveCaption,
                    statusBanner = statusBanner,
                    onTogglePower = { controller.togglePower() },
                    onMicClick = { triggerVoiceWithPermissionCheck() },
                    onDismissBanner = { controller.clearStatusBanner() }
                )

                AyraTab.MESSAGE -> MessageScreen(
                    messages = messages,
                    conversations = conversations,
                    activeConversationId = activeConvId,
                    aiStatus = aiStatus,
                    lipSyncState = lipSyncState,
                    isTyping = isTyping,
                    powerEnabled = settings.powerEnabled,
                    onSendMessage = { text -> controller.sendTextMessage(text) },
                    onVoiceInputClick = {
                        currentTab = AyraTab.VOICE
                        triggerVoiceWithPermissionCheck()
                    },
                    onSpeakText = { text ->
                        scope.launch {
                            controller.voiceEngine.speak(text, settings)
                        }
                    },
                    onNewConversation = { controller.createNewConversation() },
                    onSelectConversation = { controller.selectConversation(it) },
                    onDeleteConversation = { controller.deleteConversation(it) }
                )

                AyraTab.SETTINGS -> SettingsScreen(
                    controller = controller,
                    settings = settings,
                    availableModels = availableModels,
                    cartesiaVoices = cartesiaVoices,
                    elevenVoices = elevenVoices,
                    voiceStatus = voiceStatus,
                    conversations = conversations,
                    memoryFacts = memoryFacts
                )
            }
        }
    }

    // Explicit User Confirmation Dialog for sensitive phone commands (Calls, WhatsApp, SMS)
    pendingConfirmation?.let { req ->
        AlertDialog(
            onDismissRequest = { controller.dismissPendingAction() },
            containerColor = SurfaceCardDark,
            title = { Text(req.title, color = TextPrimary) },
            text = { Text(req.description, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = { controller.confirmPendingAction() },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                ) {
                    Text("নিশ্চিত করুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissPendingAction() }) {
                    Text("বাতিল", color = TextSecondary)
                }
            }
        )
    }
}
