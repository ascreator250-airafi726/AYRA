package com.example.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.domain.model.ActionConfirmationRequest
import com.example.domain.model.PhoneAction
import org.json.JSONObject
import java.net.URLEncoder

data class ActionExecutionResult(
    val executed: Boolean,
    val feedbackText: String,
    val confirmationRequired: ActionConfirmationRequest? = null
)

class PhoneControlExecutor(private val context: Context) {

    fun parseActionTag(rawAiReply: String): PhoneAction? {
        val match = Regex("\\[ACTION:(\\{.*?\\})\\]", RegexOption.DOT_MATCHES_ALL)
            .find(rawAiReply) ?: return null
        return runCatching {
            val json = JSONObject(match.groupValues[1])
            val type = json.optString("type").uppercase()
            val p1 = json.optString("param1").trim()
            val p2 = json.optString("param2").trim()
            when (type) {
                "OPEN_APP" -> PhoneAction.OpenApp(p1)
                "SEARCH_GOOGLE" -> PhoneAction.SearchGoogle(p1)
                "SEARCH_YOUTUBE" -> PhoneAction.SearchYouTube(p1)
                "SET_ALARM" -> {
                    val parts = p1.split(":")
                    val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
                    val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
                    PhoneAction.SetAlarm(h, m, p2.ifBlank { "AYRA Alarm" })
                }
                "SET_TIMER" -> {
                    val secs = p1.toIntOrNull()?.coerceAtLeast(1) ?: 60
                    PhoneAction.SetTimer(secs, p2.ifBlank { "AYRA Timer" })
                }
                "CHECK_BATTERY" -> PhoneAction.CheckBattery
                "ADJUST_VOLUME" -> when (p1.lowercase()) {
                    "up", "increase" -> PhoneAction.AdjustVolume(1)
                    "down", "decrease" -> PhoneAction.AdjustVolume(-1)
                    else -> PhoneAction.AdjustVolume(0)
                }
                "TOGGLE_TORCH" -> PhoneAction.ToggleTorch(p1.equals("on", true) || p1.equals("true", true))
                "OPEN_SETTINGS" -> PhoneAction.OpenAndroidSettings(p1)
                "CALL_CONTACT" -> PhoneAction.CallContact(p1)
                "SEND_WHATSAPP" -> PhoneAction.SendWhatsApp(p1, p2)
                "SEND_SMS" -> PhoneAction.SendSms(p1, p2)
                "SYSTEM_NAV" -> PhoneAction.SystemNavigation(p1)
                else -> null
            }
        }.getOrNull()
    }

    /**
     * Fast deterministic parser for clear Bengali/Sylheti/English device commands
     * so actions execute reliably even without waiting or if OpenRouter is offline.
     */
    fun tryDirectLocalCommand(userText: String): PhoneAction? {
        val low = userText.lowercase().trim()
        if (low.isBlank()) return null

        // Torch / Flashlight
        if (low.contains("torch") || low.contains("flashlight") || low.contains("টর্চ") || low.contains("ফ্ল্যাশ")) {
            val turnOff = low.contains("off") || low.contains("বন্ধ") || low.contains("নিভা")
            return PhoneAction.ToggleTorch(!turnOff)
        }

        // Battery check
        if (low.contains("battery") || low.contains("ব্যাটারি") || low.contains("চার্জ কত")) {
            return PhoneAction.CheckBattery
        }

        // Volume
        if (low.contains("volume") || low.contains("ভলিউম") || low.contains("সাউন্ড")) {
            return when {
                low.contains("up") || low.contains("increase") || low.contains("বাড়া") || low.contains("বেশি") ->
                    PhoneAction.AdjustVolume(1)
                low.contains("down") || low.contains("decrease") || low.contains("কমা") ->
                    PhoneAction.AdjustVolume(-1)
                low.contains("mute") || low.contains("মিউট") || low.contains("বন্ধ") ->
                    PhoneAction.AdjustVolume(0)
                else -> null
            }
        }

        // YouTube search
        val ytSearchMatch = Regex("(?:search youtube for|youtube search|ইউটিউবে? সার্চ করো?)\\s+(.+)").find(low)
        if (ytSearchMatch != null) {
            return PhoneAction.SearchYouTube(ytSearchMatch.groupValues[1].trim())
        }

        // Google search
        val googleMatch = Regex("(?:search google for|google search|গুগলে? সার্চ করো?)\\s+(.+)").find(low)
        if (googleMatch != null) {
            return PhoneAction.SearchGoogle(googleMatch.groupValues[1].trim())
        }

        // Direct open known apps
        val openHints = listOf("open ", "খুলো", "খোলো", "চালু করো", "ওপেন করো")
        if (openHints.any { low.contains(it) }) {
            val known = listOf(
                "youtube" to "YouTube", "ইউটিউব" to "YouTube",
                "whatsapp" to "WhatsApp", "হোয়াটসঅ্যাপ" to "WhatsApp", "হোয়াটসঅ্যাপ" to "WhatsApp",
                "instagram" to "Instagram", "ইনস্টাগ্রাম" to "Instagram",
                "facebook" to "Facebook", "ফেসবুক" to "Facebook",
                "camera" to "Camera", "ক্যামেরা" to "Camera",
                "calculator" to "Calculator", "ক্যালকুলেটর" to "Calculator",
                "gallery" to "Gallery", "গ্যালারি" to "Gallery",
                "contacts" to "Contacts", "কন্টাক্ট" to "Contacts",
                "settings" to "Settings", "সেটিংস" to "Settings", "সেটিং" to "Settings"
            )
            for ((k, target) in known) {
                if (low.contains(k)) return PhoneAction.OpenApp(target)
            }
        }

        return null
    }

    fun execute(action: PhoneAction, confirmed: Boolean = false): ActionExecutionResult {
        return when (action) {
            is PhoneAction.OpenApp -> openApp(action.appQuery)
            is PhoneAction.SearchGoogle -> searchGoogle(action.query)
            is PhoneAction.SearchYouTube -> searchYouTube(action.query)
            is PhoneAction.SetAlarm -> setAlarm(action.hour, action.minute, action.label)
            is PhoneAction.SetTimer -> setTimer(action.seconds, action.label)
            is PhoneAction.CheckBattery -> checkBatteryStatus()
            is PhoneAction.AdjustVolume -> adjustVolume(action.direction)
            is PhoneAction.ToggleTorch -> toggleTorch(action.turnOn)
            is PhoneAction.OpenAndroidSettings -> openAndroidSettings(action.section)
            is PhoneAction.SystemNavigation -> performSystemNav(action.command)
            is PhoneAction.CallContact -> {
                if (!confirmed) {
                    ActionExecutionResult(
                        executed = false,
                        feedbackText = "কল করার আগে আপনার অনুমোদন প্রয়োজন।",
                        confirmationRequired = ActionConfirmationRequest(
                            title = "ফোন কল নিশ্চিত করুন",
                            description = "আপনি কি \"${action.targetNameOrNumber}\"-কে কল করতে চান?",
                            action = action
                        )
                    )
                } else {
                    placeCall(action.targetNameOrNumber)
                }
            }
            is PhoneAction.SendWhatsApp -> {
                if (!confirmed) {
                    ActionExecutionResult(
                        executed = false,
                        feedbackText = "WhatsApp মেসেজ পাঠানোর আগে অনুমোদন প্রয়োজন।",
                        confirmationRequired = ActionConfirmationRequest(
                            title = "WhatsApp মেসেজ নিশ্চিত করুন",
                            description = "প্রাপক: ${action.recipient}\nবার্তা: ${action.message.ifBlank { "(খালি — চ্যাট খুলবে)" }}",
                            action = action
                        )
                    )
                } else {
                    sendWhatsApp(action.recipient, action.message)
                }
            }
            is PhoneAction.SendSms -> {
                if (!confirmed) {
                    ActionExecutionResult(
                        executed = false,
                        feedbackText = "SMS পাঠানোর আগে অনুমোদন প্রয়োজন।",
                        confirmationRequired = ActionConfirmationRequest(
                            title = "SMS নিশ্চিত করুন",
                            description = "প্রাপক: ${action.recipient}\nবার্তা: ${action.message}",
                            action = action
                        )
                    )
                } else {
                    sendSms(action.recipient, action.message)
                }
            }
        }
    }

    private fun openApp(appQuery: String): ActionExecutionResult {
        val q = appQuery.lowercase().trim()
        // Special system intents first
        if (q.contains("camera") || q.contains("ক্যামেরা")) {
            return launchIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "ক্যামেরা খোলা হয়েছে।", "ক্যামেরা খোলা যায়নি।")
        }
        if (q.contains("setting") || q.contains("সেটিং")) {
            return launchIntent(Intent(Settings.ACTION_SETTINGS), "অ্যান্ড্রয়েড সেটিংস খোলা হয়েছে।", "সেটিংস খোলা যায়নি।")
        }
        if (q.contains("contact") || q.contains("কন্টাক্ট")) {
            return launchIntent(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI), "কন্টাক্টস খোলা হয়েছে।", "কন্টাক্টস খোলা যায়নি।")
        }

        val knownPackages = mapOf(
            "youtube" to listOf("com.google.android.youtube"),
            "ইউটিউব" to listOf("com.google.android.youtube"),
            "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "হোয়াটসঅ্যাপ" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "instagram" to listOf("com.instagram.android"),
            "ইনস্টাগ্রাম" to listOf("com.instagram.android"),
            "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
            "ফেসবুক" to listOf("com.facebook.katana", "com.facebook.lite"),
            "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
            "ক্যালকুলেটর" to listOf("com.google.android.calculator", "com.android.calculator2"),
            "gallery" to listOf("com.google.android.apps.photos", "com.android.gallery3d"),
            "গ্যালারি" to listOf("com.google.android.apps.photos", "com.android.gallery3d")
        )

        val pm = context.packageManager
        for ((key, pkgs) in knownPackages) {
            if (q.contains(key)) {
                for (pkg in pkgs) {
                    val launch = pm.getLaunchIntentForPackage(pkg)
                    if (launch != null) {
                        return launchIntent(launch, "$appQuery খোলা হয়েছে।", "$appQuery খোলা যায়নি।")
                    }
                }
            }
        }

        // Dynamic search across launcher apps
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val matched = apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase()
            label.contains(q) || q.contains(label)
        }
        if (matched != null) {
            val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
            if (launch != null) {
                return launchIntent(launch, "${matched.loadLabel(pm)} খোলা হয়েছে।", "$appQuery খোলা যায়নি।")
            }
        }

        return ActionExecutionResult(
            executed = false,
            feedbackText = "দুঃখিত, ফোনে \"$appQuery\" অ্যাপটি খুঁজে পাওয়া যায়নি।"
        )
    }

    private fun searchGoogle(query: String): ActionExecutionResult {
        val webSearch = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra("query", query)
        }
        val res = launchIntent(webSearch, "\"$query\" গুগলে খোঁজা হচ্ছে।", "")
        if (res.executed) return res

        val encoded = URLEncoder.encode(query, "UTF-8")
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
        return launchIntent(browser, "\"$query\" ব্রাউজারে খোঁজা হচ্ছে।", "গুগল সার্চ খোলা যায়নি।")
    }

    private fun searchYouTube(query: String): ActionExecutionResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val ytAppIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
        }
        val appRes = launchIntent(ytAppIntent, "ইউটিউবে \"$query\" খোঁজা হচ্ছে।", "")
        if (appRes.executed) return appRes

        val ytWeb = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
        return launchIntent(ytWeb, "ইউটিউবে \"$query\" খোলা হচ্ছে।", "ইউটিউব সার্চ চালু করা যায়নি।")
    }

    private fun setAlarm(hour: Int, minute: Int, label: String): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(
            intent,
            String.format("%02d:%02d-এ অ্যালার্ম সেট করার স্ক্রিন খোলা হয়েছে।", hour, minute),
            "অ্যালার্ম অ্যাপ পাওয়া যায়নি।"
        )
    }

    private fun setTimer(seconds: Int, label: String): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(
            intent,
            "$seconds সেকেন্ডের টাইমার সেট করা হয়েছে।",
            "টাইমার অ্যাপ পাওয়া যায়নি।"
        )
    }

    private fun checkBatteryStatus(): ActionExecutionResult {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val chargingText = if (isCharging) "এবং চার্জ হচ্ছে" else ""
        return ActionExecutionResult(
            executed = true,
            feedbackText = "আপনার ফোনের ব্যাটারি এখন $level শতাংশ $chargingText।"
        )
    }

    private fun adjustVolume(direction: Int): ActionExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return runCatching {
            when {
                direction > 0 -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionExecutionResult(true, "মিডিয়া ভলিউম বাড়ানো হয়েছে।")
                }
                direction < 0 -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionExecutionResult(true, "মিডিয়া ভলিউম কমানো হয়েছে।")
                }
                else -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    ActionExecutionResult(true, "মিডিয়া সাউন্ড মিউট করা হয়েছে।")
                }
            }
        }.getOrElse {
            ActionExecutionResult(false, "ভলিউম পরিবর্তন করা যায়নি: ${it.localizedMessage}")
        }
    }

    private fun toggleTorch(turnOn: Boolean): ActionExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return runCatching {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionExecutionResult(false, "এই ডিভাইসে ফ্ল্যাশলাইট পাওয়া যায়নি।")

            cm.setTorchMode(cameraId, turnOn)
            val msg = if (turnOn) "ফ্ল্যাশলাইট চালু করা হয়েছে।" else "ফ্ল্যাশলাইট বন্ধ করা হয়েছে।"
            ActionExecutionResult(true, msg)
        }.getOrElse {
            ActionExecutionResult(false, "ফ্ল্যাশলাইট নিয়ন্ত্রণ করা যায়নি: ${it.localizedMessage}")
        }
    }

    private fun openAndroidSettings(section: String): ActionExecutionResult {
        val actionStr = when (section.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "battery" -> Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "overlay" -> Settings.ACTION_MANAGE_OVERLAY_PERMISSION
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(actionStr).apply {
            if (actionStr == Settings.ACTION_MANAGE_OVERLAY_PERMISSION) {
                data = Uri.parse("package:${context.packageName}")
            }
        }
        return launchIntent(intent, "নির্ধারিত সেটিংস পেজ খোলা হয়েছে।", "সেটিংস পেজ খোলা যায়নি।")
    }

    private fun performSystemNav(command: String): ActionExecutionResult {
        val service = AyraAccessibilityService.instance
            ?: return ActionExecutionResult(
                executed = false,
                feedbackText = "এই নেভিগেশন কাজটি করতে Settings থেকে AYRA AI Accessibility Service চালু করুন।"
            )
        val ok = service.performNavigation(command)
        return if (ok) {
            ActionExecutionResult(true, "নেভিগেশন সম্পন্ন হয়েছে।")
        } else {
            ActionExecutionResult(false, "নেভিগেশন কমান্ডটি কার্যকর করা যায়নি।")
        }
    }

    private fun placeCall(target: String): ActionExecutionResult {
        val phoneNumber = resolvePhoneNumber(target)
            ?: return ActionExecutionResult(
                executed = false,
                feedbackText = "\"$target\"-এর ফোন নম্বর পাওয়া যায়নি বা Contacts অনুমতি দেওয়া হয়নি।"
            )

        val hasCallPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intent = if (hasCallPerm) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$phoneNumber"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber"))
        }
        val msg = if (hasCallPerm) "$target-কে কল করা হচ্ছে।" else "$target-এর জন্য ডায়ালার খোলা হয়েছে।"
        return launchIntent(intent, msg, "কল শুরু করা যায়নি।")
    }

    private fun sendWhatsApp(recipient: String, message: String): ActionExecutionResult {
        val number = resolvePhoneNumber(recipient)?.replace(Regex("[^+0-9]"), "")
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        if (!number.isNullOrBlank()) {
            val uri = Uri.parse("https://wa.me/$number?text=$encodedMsg")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.whatsapp")
            }
            val directRes = launchIntent(intent, "$recipient-এর WhatsApp চ্যাট খোলা হয়েছে।", "")
            if (directRes.executed) return directRes
        }
        // Fallback: open WhatsApp share text chooser
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            setPackage("com.whatsapp")
        }
        return launchIntent(
            sendIntent,
            "WhatsApp খোলা হয়েছে — প্রাপক নির্বাচন করে পাঠান।",
            "ফোনে WhatsApp ইনস্টল করা নেই।"
        )
    }

    private fun sendSms(recipient: String, message: String): ActionExecutionResult {
        val number = resolvePhoneNumber(recipient) ?: ""
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            putExtra("sms_body", message)
        }
        return launchIntent(
            intent,
            "SMS অ্যাপ খোলা হয়েছে — অনুগ্রহ করে পাঠান বাটন চাপুন।",
            "SMS অ্যাপ খোলা যায়নি।"
        )
    }

    private fun resolvePhoneNumber(target: String): String? {
        val digitsOnly = target.replace(Regex("[^+0-9]"), "")
        if (digitsOnly.length >= 5) return digitsOnly

        val hasContactsPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContactsPerm) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$target%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(1)
                } else null
            }
        }.getOrNull()
    }

    private fun launchIntent(intent: Intent, successMsg: String, failMsg: String): ActionExecutionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ActionExecutionResult(true, successMsg)
        }.getOrElse {
            ActionExecutionResult(false, failMsg.ifBlank { "অ্যাকশনটি চালানো যায়নি।" })
        }
    }
}
