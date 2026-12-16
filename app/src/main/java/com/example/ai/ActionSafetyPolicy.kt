package com.example.ai

/**
 * Deterministic security & OS-policy safety layer for HUMU AI actions.
 * - Filters AI tool outputs against a strict action allowlist.
 * - Enforces explicit user confirmation before sensitive external or destructive device actions.
 * - Documents supported capabilities vs Android OS restrictions transparently.
 */
data class PendingActionConfirmation(
    val id: Long,
    val actions: List<HumuAction>,
    val titleEn: String,
    val titleBn: String,
    val summaryEn: String,
    val summaryBn: String,
    val previewDetail: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class VoiceConfirmDecision {
    CONFIRM,
    CANCEL,
    AMBIGUOUS
}

data class SupportedActionCapability(
    val title: String,
    val description: String,
    val requiresConfirmation: Boolean,
    val osLimitationNote: String? = null
)

object ActionSafetyPolicy {

    val ALLOWED_ACTIONS: Set<String> = setOf(
        "none",
        "open_app",
        "open_website",
        "scroll_down",
        "scroll_up",
        "scroll_left",
        "scroll_right",
        "tap_text",
        "type_text",
        "back",
        "home",
        "recents",
        "notifications",
        "quick_settings",
        "screenshot",
        "lock_screen",
        "power_menu",
        "read_screen",
        "torch_on",
        "torch_off",
        "volume_up",
        "volume_down",
        "volume_mute",
        "volume_unmute",
        "send_sms",
        "send_whatsapp",
        "send_email",
        "dial",
        "settings_panel",
        "set_alarm",
        "set_timer",
        "add_calendar_event",
        "open_maps",
        "navigate_maps",
        "copy_clipboard",
        "read_clipboard",
        "battery_status",
        "time_date",
        "search_web",
        "play_song",
        "media_control",
        "remember_fact"
    )

    val SENSITIVE_CONFIRM_ACTIONS: Set<String> = setOf(
        "send_sms",
        "send_whatsapp",
        "send_email",
        "dial",
        "lock_screen",
        "power_menu",
        "open_website"
    )

    fun isAllowedAction(actionType: String): Boolean =
        actionType.trim().lowercase() in ALLOWED_ACTIONS

    fun requiresConfirmation(action: HumuAction): Boolean {
        val type = action.type.trim().lowercase()
        if (type in SENSITIVE_CONFIRM_ACTIONS) return true
        // Auto-submitting typed text into external apps (e.g., pressing Send) also requires confirmation
        if (type == "type_text" &&
            (action.extra.equals("submit", ignoreCase = true) || action.extra.equals("send", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    fun requiresConfirmation(actions: List<HumuAction>): Boolean =
        actions.any { requiresConfirmation(it) }

    fun buildConfirmationRequest(
        id: Long,
        actions: List<HumuAction>
    ): PendingActionConfirmation {
        val primary = actions.firstOrNull { requiresConfirmation(it) } ?: actions.first()
        val (titleEn, titleBn, summaryEn, summaryBn) = when (primary.type) {
            "send_whatsapp" -> Quad(
                "Confirm WhatsApp Message",
                "হোয়াটসঅ্যাপ মেসেজ কনফার্ম করুন",
                "Open WhatsApp compose for '${primary.target.ifBlank { "selected contact" }}'?",
                "'${primary.target.ifBlank { "নির্বাচিত কনট্যাক্ট" }}'-কে হোয়াটসঅ্যাপে মেসেজ পাঠানোর স্ক্রিন খুলব?"
            )
            "send_sms" -> Quad(
                "Confirm SMS Compose",
                "এসএমএস কনফার্ম করুন",
                "Open SMS composer for '${primary.target.ifBlank { "recipient" }}'?",
                "'${primary.target.ifBlank { "প্রাপক" }}'-কে এসএমএস পাঠানোর স্ক্রিন খুলব?"
            )
            "send_email" -> Quad(
                "Confirm Email Compose",
                "ইমেইল কনফার্ম করুন",
                "Open email app for '${primary.target.ifBlank { "recipient" }}'?",
                "'${primary.target.ifBlank { "প্রাপক" }}'-কে ইমেইল পাঠানোর স্ক্রিন খুলব?"
            )
            "dial" -> Quad(
                "Confirm Phone Dialer",
                "কল ডায়ালার কনফার্ম করুন",
                "Open phone dialer for '${primary.target.ifBlank { "contact" }}'?",
                "'${primary.target.ifBlank { "নম্বর" }}'-এ কল করার ডায়ালার খুলব?"
            )
            "lock_screen" -> Quad(
                "Confirm Screen Lock",
                "স্ক্রিন লক কনফার্ম করুন",
                "Lock your phone screen now?",
                "এখনই ফোনের স্ক্রিন লক করব?"
            )
            "power_menu" -> Quad(
                "Confirm Power Menu",
                "পাওয়ার মেনু কনফার্ম করুন",
                "Open the system power menu?",
                "সিস্টেম পাওয়ার মেনু খুলব?"
            )
            "open_website" -> Quad(
                "Confirm Opening Link",
                "ওয়েব লিংক খোলার অনুমতি",
                "Open '${primary.target}' in your browser?",
                "ব্রাউজারে '${primary.target}' খুলব?"
            )
            "type_text" -> Quad(
                "Confirm Type & Submit",
                "টাইপ ও সাবমিট কনফার্ম করুন",
                "Type '${primary.target}' and submit in active app?",
                "সক্রিয় অ্যাপে '${primary.target}' লিখে সাবমিট করব?"
            )
            else -> Quad(
                "Confirm Action",
                "অ্যাকশন কনফার্ম করুন",
                "Proceed with '${primary.type}'?",
                "'${primary.type}' কাজটি সম্পন্ন করব?"
            )
        }

        val detail = buildString {
            append("Action: ").append(primary.type)
            if (primary.target.isNotBlank()) {
                append("\nTarget: ").append(primary.target.take(140))
            }
            if (primary.extra.isNotBlank()) {
                append("\nContent: ").append(primary.extra.take(240))
            }
            if (actions.size > 1) {
                append("\nSteps: ").append(actions.joinToString(" -> ") { it.type })
            }
        }

        return PendingActionConfirmation(
            id = id,
            actions = actions,
            titleEn = titleEn,
            titleBn = titleBn,
            summaryEn = summaryEn,
            summaryBn = summaryBn,
            previewDetail = detail
        )
    }

    fun parseVoiceConfirmation(transcript: String): VoiceConfirmDecision {
        val lower = transcript.trim().lowercase()
        if (lower.isEmpty()) return VoiceConfirmDecision.AMBIGUOUS

        val cancelMatches = listOf(
            "না", "বাদ দাও", "বাতিল", "ক্যানসেল", "থামো", "দরকার নেই", "পাঠাবে না", "পাঠিয়ো না",
            "no", "cancel", "stop", "abort", "never mind", "don't", "do not", "na", "bad dao"
        )
        if (cancelMatches.any { lower == it || lower.startsWith("$it ") || " $it" in lower }) {
            return VoiceConfirmDecision.CANCEL
        }

        val confirmMatches = listOf(
            "হ্যাঁ", "জি হ্যাঁ", "পাঠাও", "কনফার্ম", "করো", "চালু করো", "ঠিক আছে",
            "yes", "confirm", "proceed", "send it", "do it", "go ahead", "ha", "haa", "pathao", "koro"
        )
        if (confirmMatches.any { lower == it || lower.startsWith("$it ") || " $it" in lower }) {
            return VoiceConfirmDecision.CONFIRM
        }

        return VoiceConfirmDecision.AMBIGUOUS
    }

    val supportedCapabilities: List<SupportedActionCapability> = listOf(
        SupportedActionCapability(
            title = "Voice Conversation (Bangla & English)",
            description = "Push-to-talk mic with editable chat draft, female Studio/Google TTS playback, Pause/Resume/Stop/Replay, and Audio Focus handling.",
            requiresConfirmation = false
        ),
        SupportedActionCapability(
            title = "Phone Controls & Utilities",
            description = "Flashlight, Volume, Alarms/Timers (Bangladesh time-aware), Calendar events, Maps, Music search/media keys, Battery & Time.",
            requiresConfirmation = false,
            osLimitationNote = "Wi-Fi/Mobile Data toggles open Android quick settings panels because Android restricts third-party apps from toggling radio state directly."
        ),
        SupportedActionCapability(
            title = "Accessibility Screen Control (Opt-In)",
            description = "Scroll, Tap visible labels, Type text, Read screen summary, Back/Home/Recents, and Floating Dot overlay across apps.",
            requiresConfirmation = true,
            osLimitationNote = "Requires explicit user activation in Android Accessibility Settings. Sensitive typing+submit and Screen Lock require confirmation."
        ),
        SupportedActionCapability(
            title = "Messaging, Email & Calling (With Confirmation)",
            description = "Prepares SMS, WhatsApp, Email, and Dialer intents with recipient + message preview before launching.",
            requiresConfirmation = true,
            osLimitationNote = "Android/WhatsApp policies do not allow silent background message sending or silent call placement without user-facing compose/dialer confirmation."
        ),
        SupportedActionCapability(
            title = "Notification Monitor (Opt-In Allowlist)",
            description = "Optionally summarizes recent notifications only from user-selected allowed apps when Notification Listener is enabled.",
            requiresConfirmation = false,
            osLimitationNote = "Disabled for all apps until allowlisted or explicitly granted in Android Notification Access settings."
        ),
        SupportedActionCapability(
            title = "Optional Wake Word ('Hey HUMU')",
            description = "Off by default. When enabled by user with Microphone permission, runs with a persistent visible foreground notification.",
            requiresConfirmation = false,
            osLimitationNote = "Android battery optimization and manufacturer background limits may pause SpeechRecognizer during deep sleep."
        )
    )

    private data class Quad(
        val a: String,
        val b: String,
        val c: String,
        val d: String
    )
}
