package com.example.ai

import com.example.data.prefs.LanguageMode
import java.util.Calendar

data class HumuAction(
    val type: String,
    val target: String = "",
    val extra: String = ""
)

data class HumuBrainResult(
    val reply: String,
    val actions: List<HumuAction> = emptyList(),
    val engineLabel: String,
    val memoryToSave: String? = null
) {
    constructor(
        reply: String,
        action: HumuAction?,
        engineLabel: String
    ) : this(
        reply = reply,
        actions = listOfNotNull(action),
        engineLabel = engineLabel
    )

    val action: HumuAction?
        get() = actions.firstOrNull()
}

object OfflineCommandEngine {

    fun tryHandleLocally(
        input: String,
        bossName: String,
        languageMode: LanguageMode,
        forceConversationalFallback: Boolean
    ): HumuBrainResult? {
        val text = input.trim()
        val lower = text.lowercase()
        val firstName = bossName.substringBefore(" ").ifBlank { "Rakib" }
        val useBn = languageMode != LanguageMode.ENGLISH

        val isQuestion = isInformationalQuestion(lower)

        // 0. Quick Status Queries (Battery, Time/Date, Clipboard) — instant local response
        when {
            matchesAny(lower, "battery", "charge koto", "চার্জ কত", "ব্যাটারি") && (!isQuestion || lower.contains("কত") || lower.contains("status") || lower.contains("koto")) -> {
                return HumuBrainResult(
                    reply = if (useBn) "ব্যাটারি দেখে বলছি বস..." else "Checking your battery now, $firstName.",
                    action = HumuAction("battery_status"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "read clipboard", "clipboard poro", "ক্লিপবোর্ড") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ক্লিপবোর্ড দেখছি..." else "Reading clipboard...",
                    action = HumuAction("read_clipboard"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "what time", "current time", "koyta baje", "ajke ki bar", "ajke koto tarikh", "কয়টা বাজে", "সময় কত", "আজকে কী বার", "তারিখ কত") -> {
                return HumuBrainResult(
                    reply = if (useBn) "সময় দেখে বলছি বস..." else "Checking current time...",
                    action = HumuAction("time_date"),
                    engineLabel = "Instant Agent"
                )
            }
        }

        // 1. Scroll & Gesture Controls
        when {
            matchesAny(lower, "scroll down", "niche scroll", "niche jao", "নিচে যাও", "স্ক্রল ডাউন", "নিচে স্ক্রল", "নিচে নামো", "নিচে নামাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "জি বস, নিচে স্ক্রল করে দিলাম।" else "Scrolling down for you, $firstName.",
                    action = HumuAction("scroll_down"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "scroll up", "upore scroll", "upore jao", "উপরে যাও", "স্ক্রল আপ", "উপরে স্ক্রল", "উপরে ওঠো", "উপরে উঠো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "জি বস, উপরে স্ক্রল করেছি।" else "Scrolling up, $firstName.",
                    action = HumuAction("scroll_up"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "scroll left", "bame scroll", "বামে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "বামে স্ক্রল করেছি।" else "Swiped left.",
                    action = HumuAction("scroll_left"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "scroll right", "dane scroll", "ডানে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ডানে স্ক্রল করেছি।" else "Swiped right.",
                    action = HumuAction("scroll_right"),
                    engineLabel = "Instant Agent"
                )
            }
        }

        // 2. Global Navigation (only exact/clear voice commands so normal AI questions aren't hijacked)
        when {
            matchesAny(lower, "go back", "back koro", "pichone jao", "ব্যাক করো", "পিছনে যাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "আগের স্ক্রিনে ফিরে গেলাম।" else "Going back.",
                    action = HumuAction("back"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "go home", "home screen", "হোম স্ক্রিন", "হোমে যাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "হোম স্ক্রিনে নিয়ে এসেছি।" else "Going to home screen.",
                    action = HumuAction("home"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "recent apps", "recents", "রিসেন্ট অ্যাপ") -> {
                return HumuBrainResult(
                    reply = if (useBn) "রিসেন্ট অ্যাপস দেখাচ্ছি।" else "Opening recent apps.",
                    action = HumuAction("recents"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "open notification", "show notification", "নোটিফিকেশন দেখাও", "নোটিফিকেশন নামাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "নোটিফিকেশন প্যানেল নামিয়েছি।" else "Opening notifications.",
                    action = HumuAction("notifications"),
                    engineLabel = "Instant Agent"
                )
            }
            !isQuestion && matchesAny(lower, "take screenshot", "screenshot nao", "স্ক্রিনশট নাও", "স্ক্রিনশট তুলো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "স্ক্রিনশট নিচ্ছি বস!" else "Taking a screenshot now.",
                    action = HumuAction("screenshot"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "read screen", "read this screen", "screen poro", "ki ache screen", "স্ক্রিন পড়ো", "পড়ে শোনাও", "স্ক্রিনে কি আছে", "স্ক্রিনে কী আছে", "স্ক্রিন দেখো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "দেখছি স্ক্রিনে কী আছে..." else "Reading what's on your screen...",
                    action = HumuAction("read_screen"),
                    engineLabel = "Instant Agent"
                )
            }
            !isQuestion && matchesAny(lower, "lock screen", "phone lock koro", "ফোন লক করো", "স্ক্রিন লক করো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ফোন লক করে দিচ্ছি।" else "Locking the screen.",
                    action = HumuAction("lock_screen"),
                    engineLabel = "Instant Agent"
                )
            }
        }

        // 3. Hardware & System Controls (guarded against informational questions)
        val hasToggleOrOpenVerb = matchesAny(
            lower,
            "on", "off", "open", "turn", "chalu", "bondho", "jalao", "jalaw", "jala", "nibhao", "setting", "panel",
            "অন", "অফ", "চালু", "বন্ধ", "জ্বালাও", "নিভাও", "খোলো", "খুলো", "সেটিং"
        )
        if (!isQuestion || hasToggleOrOpenVerb) {
            when {
                matchesAny(
                    lower,
                    "flashlight off", "torch off", "light off", "flash off", "flash bondho", "flash nibhao",
                    "টর্চ অফ", "লাইট বন্ধ", "ফ্ল্যাশলাইট অফ", "ফ্ল্যাশ অফ", "ফ্ল্যাশ বন্ধ", "ফ্ল্যাশ নিভাও"
                ) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "ফ্ল্যাশলাইট বন্ধ করে দিয়েছি বস।" else "Flashlight turned off.",
                        action = HumuAction("torch_off"),
                        engineLabel = "Instant Agent"
                    )
                }
                matchesAny(
                    lower,
                    "flashlight on", "torch on", "light on", "flash jalao", "flash jalaw", "flash jala", "flash on",
                    "টর্চ অন", "লাইট জ্বালাও", "ফ্ল্যাশলাইট অন", "ফ্ল্যাশ জ্বালাও", "ফ্ল্যাশ অন", "ফ্ল্যাশলাইট জ্বালাও"
                ) || (!isQuestion && lower in setOf("flashlight", "ফ্ল্যাশলাইট")) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "ফ্ল্যাশলাইট জ্বালিয়ে দিয়েছি বস।" else "Flashlight turned on.",
                        action = HumuAction("torch_on"),
                        engineLabel = "Instant Agent"
                    )
                }
                matchesAny(lower, "volume up", "sound baraw", "ভলিউম বাড়াও", "সাউন্ড বাড়াও") -> {
                    return HumuBrainResult(
                        reply = if (useBn) "সাউন্ড বাড়িয়ে দিলাম।" else "Volume increased.",
                        action = HumuAction("volume_up"),
                        engineLabel = "Instant Agent"
                    )
                }
                matchesAny(lower, "volume down", "sound komaw", "ভলিউম কমাও", "সাউন্ড কমাও") -> {
                    return HumuBrainResult(
                        reply = if (useBn) "সাউন্ড কমিয়ে দিলাম।" else "Volume lowered.",
                        action = HumuAction("volume_down"),
                        engineLabel = "Instant Agent"
                    )
                }
                matchesAny(lower, "mute phone", "silent koro", "মিউট করো", "সাইলেন্ট করো") -> {
                    return HumuBrainResult(
                        reply = if (useBn) "ফোন মিউট করে দিয়েছি।" else "Phone muted.",
                        action = HumuAction("volume_mute"),
                        engineLabel = "Instant Agent"
                    )
                }
                matchesAny(lower, "unmute", "আনমিউট") -> {
                    return HumuBrainResult(
                        reply = if (useBn) "সাউন্ড আনমিউট করে দিয়েছি।" else "Phone unmuted.",
                        action = HumuAction("volume_unmute"),
                        engineLabel = "Instant Agent"
                    )
                }
                !isQuestion && matchesAny(
                    lower,
                    "mobile data on", "mobile data off", "data on", "data off", "data chalu", "data bondho", "internet on", "net on",
                    "ডাটা অন", "ডাটা চালু", "ডাটা অফ", "ডাটা বন্ধ", "মোবাইল ডাটা অন", "মোবাইল ডাটা অফ", "ইন্টারনেট অন", "নেট চালু"
                ) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "মোবাইল ডাটা ও ইন্টারনেট কন্ট্রোল প্যানেল খুলে দিলাম বস।" else "Opening Mobile Data & Internet panel.",
                        action = HumuAction("settings_panel", "data"),
                        engineLabel = "Instant Agent"
                    )
                }
                !isQuestion && matchesAny(lower, "hotspot on", "hotspot off", "open hotspot", "হটস্পট অন", "হটস্পট চালু", "হটস্পট অফ") -> {
                    return HumuBrainResult(
                        reply = if (useBn) "হটস্পট সেটিংস খুলে দিচ্ছি বস।" else "Opening Hotspot settings.",
                        action = HumuAction("settings_panel", "hotspot"),
                        engineLabel = "Instant Agent"
                    )
                }
                !isQuestion && matchesAny(
                    lower,
                    "open wifi", "wifi setting", "wifi on", "wifi off", "wifi chalu", "wifi bondho",
                    "ওয়াইফাই সেটিং", "ওয়াইফাই অন", "ওয়াইফাই চালু", "ওয়াইফাই অফ", "ওয়াইফাই বন্ধ"
                ) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "ওয়াইফাই কন্ট্রোল প্যানেল খুলে দিলাম বস।" else "Opening Wi-Fi panel.",
                        action = HumuAction("settings_panel", "wifi"),
                        engineLabel = "Instant Agent"
                    )
                }
                !isQuestion && matchesAny(
                    lower,
                    "open bluetooth", "bluetooth setting", "bluetooth on", "bluetooth off", "bluetooth chalu", "bluetooth bondho",
                    "ব্লুটুথ সেটিং", "ব্লুটুথ অন", "ব্লুটুথ চালু", "ব্লুটুথ অফ", "ব্লুটুথ বন্ধ"
                ) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "ব্লুটুথ সেটিংস খুলে দিচ্ছি বস।" else "Opening Bluetooth settings.",
                        action = HumuAction("settings_panel", "bluetooth"),
                        engineLabel = "Instant Agent"
                    )
                }
                !isQuestion && matchesAny(
                    lower,
                    "location on", "location off", "gps on", "gps off", "open location", "location setting",
                    "লোকেশন অন", "লোকেশন চালু", "লোকেশন অফ", "জিপিএস অন", "লোকেশন সেটিং"
                ) -> {
                    return HumuBrainResult(
                        reply = if (useBn) "লোকেশন ও জিপিএস সেটিংস খুলে দিচ্ছি বস।" else "Opening Location settings.",
                        action = HumuAction("settings_panel", "location"),
                        engineLabel = "Instant Agent"
                    )
                }
            }
        }

        // 3.4 Timer & Natural Bengali/English Alarm + Task Reminder extraction
        extractTimerSeconds(lower)?.let { secs ->
            return HumuBrainResult(
                reply = if (useBn) "জি বস, টাইমার সেট করে দিচ্ছি।" else "Setting your timer right now, $firstName.",
                action = HumuAction("set_timer", "HUMU Timer", secs.toString()),
                engineLabel = "Instant Agent"
            )
        }
        extractAlarmAndTask(text)?.let { alarm ->
            val dayLabelBn = when (alarm.dayOffset) {
                0 -> "আজ"
                1 -> "কাল"
                2 -> "পরশু"
                else -> "${alarm.dayOffset} দিন পর"
            }
            val periodBn = when (alarm.hour) {
                in 4..5 -> "ভোর"
                in 6..11 -> "সকাল"
                in 12..15 -> "দুপুর"
                in 16..17 -> "বিকেল"
                in 18..19 -> "সন্ধ্যা"
                else -> "রাত"
            }
            val displayHour = when {
                alarm.hour == 0 -> 12
                alarm.hour > 12 -> alarm.hour - 12
                else -> alarm.hour
            }
            val timeFormatted = String.format("%d:%02d", displayHour, alarm.minute)
            val reply = if (useBn) {
                "জি $firstName বস, $dayLabelBn $periodBn $timeFormatted-টায় '${alarm.label}'-এর জন্য অ্যালার্ম ও রিমাইন্ডার সেট করে দিচ্ছি।"
            } else {
                "Setting alarm & reminder for '${alarm.label}' at $timeFormatted on ${if (alarm.dayOffset == 1) "tomorrow" else "today"}, $firstName Boss."
            }
            return HumuBrainResult(
                reply = reply,
                actions = listOf(HumuAction("set_alarm", alarm.label, "${alarm.hour}:${alarm.minute}|${alarm.dayOffset}")),
                engineLabel = "Instant Agent",
                memoryToSave = "$dayLabelBn $periodBn $timeFormatted-টায় কাজ: ${alarm.label}"
            )
        }

        // 3.5 Google Maps Location / Navigation Commands
        extractMapsQuery(text)?.let { (place, isNav) ->
            return HumuBrainResult(
                reply = if (isNav) {
                    if (useBn) "ম্যাপে '$place'-এর রাস্তা কানেক্ট করে দিচ্ছি বস।" else "Connecting navigation to $place in Google Maps."
                } else {
                    if (useBn) "ম্যাপে '$place' দেখাচ্ছি বস।" else "Showing $place on Google Maps."
                },
                action = HumuAction(if (isNav) "navigate_maps" else "open_maps", place),
                engineLabel = "Instant Agent"
            )
        }

        // 3.6 Music / Song Play & Change Controls
        when {
            matchesAny(lower, "next song", "change song", "skip song", "porer gaan", "gaan change", "গান পাল্টাও", "নেক্সট গান", "পরের গান") -> {
                return HumuBrainResult(
                    reply = if (useBn) "পরবর্তী গান চালু করে দিচ্ছি।" else "Skipping to the next song.",
                    action = HumuAction("media_control", "", "next"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "previous song", "prev song", "ager gaan", "আগের গান") -> {
                return HumuBrainResult(
                    reply = if (useBn) "আগের গান চালু করছি।" else "Going back to the previous song.",
                    action = HumuAction("media_control", "", "previous"),
                    engineLabel = "Instant Agent"
                )
            }
            matchesAny(lower, "pause song", "pause music", "stop music", "gaan bondho", "গান বন্ধ", "গান থামাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "গান থামিয়ে দিয়েছি।" else "Paused the music.",
                    action = HumuAction("media_control", "", "pause"),
                    engineLabel = "Instant Agent"
                )
            }
        }
        extractSongToPlay(text)?.let { (songQuery, preferredApp) ->
            val targetLabel = songQuery.ifBlank { if (preferredApp == "youtube") "YouTube গান" else "গান" }
            return HumuBrainResult(
                reply = if (useBn) "জি $firstName বস, $targetLabel চালু করছি।" else "Playing $targetLabel for you, $firstName.",
                action = HumuAction("play_song", songQuery, preferredApp),
                engineLabel = "Instant Agent"
            )
        }

        // 3.8 Website & Typing Commands
        extractWebsiteUrl(text)?.let { url ->
            return HumuBrainResult(
                reply = if (useBn) "$url ওয়েবসাইট খুলে দিচ্ছি।" else "Opening $url.",
                action = HumuAction("open_website", url),
                engineLabel = "Instant Agent"
            )
        }
        extractTypeText(text)?.let { toType ->
            return HumuBrainResult(
                reply = if (useBn) "'$toType' লিখে দিয়েছি।" else "Typed '$toType'.",
                action = HumuAction("type_text", toType, "submit"),
                engineLabel = "Instant Agent"
            )
        }

        // 4. Open App patterns (only simple "open X" without multi-step "and ...")
        if (!lower.contains(" and ") && !lower.contains(" এবং ") && !lower.contains(" আর ")) {
            extractAppToOpen(lower)?.let { appName ->
                return HumuBrainResult(
                    reply = if (useBn) "জি $firstName বস, $appName খুলে দিচ্ছি।" else "Opening $appName for you, $firstName.",
                    action = HumuAction("open_app", appName),
                    engineLabel = "Instant Agent"
                )
            }
        }

        // 5. Send Message patterns (only when offline or explicit simple command)
        if (forceConversationalFallback) {
            extractMessageCommand(text)?.let { (recipient, body, isWa) ->
                return HumuBrainResult(
                    reply = if (useBn) "$recipient-কে মেসেজ পাঠানোর জন্য তৈরি করছি।" else "Preparing message for $recipient.",
                    action = HumuAction(if (isWa) "send_whatsapp" else "send_sms", recipient, body),
                    engineLabel = "Offline Engine"
                )
            }
        }

        // 6. Call patterns
        extractCallTarget(lower)?.let { target ->
            return HumuBrainResult(
                reply = if (useBn) "$target-কে কল করার ডায়ালার খুলছি।" else "Opening dialer for $target.",
                action = HumuAction("dial", target),
                engineLabel = "Instant Agent"
            )
        }

        // 7. Tap text pattern
        if (lower.startsWith("tap ") || lower.startsWith("click ")) {
            val target = text.substringAfter(" ").trim()
            if (target.isNotBlank()) {
                return HumuBrainResult(
                    reply = if (useBn) "$target-এ ট্যাপ করছি।" else "Tapping $target.",
                    action = HumuAction("tap_text", target),
                    engineLabel = "Instant Agent"
                )
            }
        }

        if (!forceConversationalFallback) return null

        // 8. Offline Conversational & Boss Rakib Mahmud Care Responses
        return buildOfflineChatReply(lower, firstName, useBn)
    }

    private fun buildOfflineChatReply(lower: String, firstName: String, useBn: Boolean): HumuBrainResult {
        val bdCal = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Dhaka"))
        val hour = bdCal.get(Calendar.HOUR_OF_DAY)
        val timeGreetingBn = when (hour) {
            in 4..6 -> "শুভ সকাল"
            in 7..11 -> "শুভ সকাল"
            in 12..15 -> "শুভ দুপুর"
            in 16..19 -> "শুভ সন্ধ্যা"
            else -> "শুভ রাত্রি"
        }
        val careFollowUpBn = when (hour) {
            in 4..6 -> "ফজরের নামাজ পড়েছেন তো? একটু পানি খেয়ে নিন!"
            in 7..10 -> "সকালের নাস্তা করেছেন তো? আজকের গুরুত্বপূর্ণ কাজগুলো বলুন, আমি গুছিয়ে দিই।"
            in 13..14 -> "যোহরের নামাজ ও দুপুরের খাবার খেয়েছেন তো বস?"
            in 16..17 -> "আসরের নামাজের সময়—কাজের ফাঁকে একটু বিশ্রাম নিন।"
            in 18..19 -> "মাগরিবের নামাজ হয়েছে তো? কোনো জরুরি কাজ থাকলে বলুন।"
            in 20..21 -> "এশার নামাজ ও রাতের খাবার খেয়ে নিয়েছেন তো?"
            in 22..23, in 0..3 -> "অনেক রাত হয়েছে, জরুরি কাজ না থাকলে ঘুমিয়ে পড়ুন বস!"
            else -> "সব ঠিকঠাক চলছে তো?"
        }

        val reply = when {
            matchesAny(lower, "kemon acho", "kemon aso", "how are you", "কেমন আছো", "কেমন আছেন") -> {
                if (useBn) {
                    "আমি একদম ভালো আছি $firstName বস! আপনি কেমন আছেন? $careFollowUpBn"
                } else {
                    "I'm doing wonderful, $firstName! More importantly, how are you feeling right now?"
                }
            }
            matchesAny(lower, "assalamu", "salam", "hi", "hello", "hey", "humu", "হ্যালো", "হাই", "সালাম") -> {
                if (useBn) {
                    "ওয়ালাইকুম আসসালাম, $timeGreetingBn $firstName বস! $careFollowUpBn"
                } else {
                    "Hello $firstName Boss! HUMU is right here with you. How can I help right now?"
                }
            }
            matchesAny(lower, "amar nam", "my name", "who am i", "boss", "আমার নাম", "আমি কে") -> {
                if (useBn) {
                    "আপনি আমার প্রিয় বস রাকিব মাহমুদ! সবসময় আপনার খেয়াল রাখাই আমার কাজ।"
                } else {
                    "You are my boss, Rakib Mahmud! I'm always here looking out for you."
                }
            }
            matchesAny(lower, "khawa", "eat", "tired", "klanto", "খাওয়া", "ক্লান্ত", "মন খারাপ") -> {
                if (useBn) {
                    "বস রাকিব, নিজের শরীরের যত্ন নেওয়া কিন্তু সবচেয়ে জরুরি! সময়মতো খাবার আর পানি খেয়ে একটু বিশ্রাম নিন।"
                } else {
                    "Please take care of yourself, $firstName! Drink some water, eat well, and take a breather."
                }
            }
            else -> {
                if (useBn) {
                    "আমি অফলাইন মোডে আছি বস রাকিব, তবুও অ্যালার্ম সেট করা, অ্যাপ খোলা, স্ক্রল, গান চালানো, ফ্ল্যাশলাইট, টাইমার আর কল করার কাজগুলো করতে পারব।"
                } else {
                    "I'm currently in Offline Mode, $firstName, so I can still set alarms, open apps, scroll, play songs, check battery, or dial contacts."
                }
            }
        }
        return HumuBrainResult(reply = reply, action = null, engineLabel = "Offline Brain")
    }

    private data class ParsedAlarmTask(
        val hour: Int,
        val minute: Int,
        val dayOffset: Int,
        val label: String
    )

    private fun normalizeDigits(input: String): String {
        val bnDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        val out = StringBuilder(input.length)
        for (ch in input) {
            val idx = bnDigits.indexOf(ch)
            out.append(if (idx >= 0) ('0' + idx) else ch)
        }
        return out.toString()
    }

    private fun extractAlarmAndTask(rawText: String): ParsedAlarmTask? {
        val text = normalizeDigits(rawText)
        val lower = text.lowercase()

        val hasExplicitAlarm = matchesAny(
            lower,
            "alarm", "alam", "elam", "alerm",
            "অ্যালার্ম", "এলার্ম", "এলাম",
            "reminder", "রিমাইন্ডার", "মনে করিয়ে", "mone koriye"
        )
        val hasDayWord = matchesAny(
            lower,
            "কাল", "কালকে", "আগামীকাল", "আজ", "আজকে", "পরশু",
            "kal", "kalke", "ajk", "ajke", "porshu", "tomorrow", "today"
        )
        val hasPeriodWord = matchesAny(
            lower,
            "ভোর", "ফজর", "সকাল", "দুপুর", "যোহর", "বিকেল", "আসর", "সন্ধ্যা", "মাগরিব", "রাত", "এশা",
            "bhor", "fajr", "sokal", "shokal", "dupur", "duour", "bikal", "bikel", "sondha", "shondha", "rat", "raat",
            "morning", "noon", "afternoon", "evening", "night"
        )
        val hasTaskVerb = matchesAny(
            lower,
            "কাজ", "মিটিং", "ক্লাস", "ওষুধ", "নামাজ", "ডাক্তার", "পড়া", "যাব", "সেট",
            "kaj", "meeting", "class", "set koro", "set kore"
        )

        if (!hasExplicitAlarm && !(hasDayWord && hasPeriodWord && hasTaskVerb)) {
            return null
        }

        val dayOffset = when {
            Regex("(?:^|[\\s,])(?:পরশু|porshu|day after tomorrow)(?=[\\s,.!?]|$)").containsMatchIn(lower) -> 2
            Regex("(?:^|[\\s,])(?:কালকে|কাল|আগামীকাল|kal|kalke|tomorrow)(?=[\\s,.!?]|$)").containsMatchIn(lower) -> 1
            else -> 0
        }

        val isBhor = matchesAny(lower, "ভোর", "ফজর", "bhor", "fajr")
        val isSokal = matchesAny(lower, "সকাল", "sokal", "shokal", "morning")
        val isDupur = matchesAny(lower, "দুপুর", "যোহর", "dupur", "duour", "noon", "afternoon", "johr")
        val isBikal = matchesAny(lower, "বিকেল", "আসর", "bikal", "bikel", "asr")
        val isSondha = matchesAny(lower, "সন্ধ্যা", "মাগরিব", "sondha", "shondha", "evening", "maghrib")
        val isRat = matchesAny(lower, "রাত", "এশা", "rat", "raat", "night", "isha")
        val hasPm = Regex("\\b(pm|p\\.m\\.)\\b").containsMatchIn(lower)
        val hasAm = Regex("\\b(am|a\\.m\\.)\\b").containsMatchIn(lower)

        var parsedHour: Int? = null
        var parsedMinute = 0

        val colonTime = Regex("\\b(\\d{1,2})[:.](\\d{1,2})\\b").find(lower)
        if (colonTime != null) {
            parsedHour = colonTime.groupValues[1].toIntOrNull()
            parsedMinute = (colonTime.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
        } else {
            val taMatch = Regex("(\\d{1,2})\\s*(?:টায়|টায়|টা|tay|ta|baje|বাজে)(?:\\s*(\\d{1,2}))?").find(lower)
                ?: Regex("(?:at|for|time)\\s*(\\d{1,2})(?:\\s*(\\d{1,2}))?\\b").find(lower)
                ?: Regex("(\\d{1,2})\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)").find(lower)
            if (taMatch != null) {
                parsedHour = taMatch.groupValues[1].toIntOrNull()
                if (taMatch.groupValues.size > 2 && taMatch.groupValues[2].isNotBlank()) {
                    parsedMinute = (taMatch.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
                }
            }
        }

        if (lower.contains("সাড়ে") || lower.contains("sade") || lower.contains("share")) {
            parsedMinute = 30
        }

        var hour24 = parsedHour ?: when {
            isBhor -> 5
            isSokal -> 8
            isDupur -> 13
            isBikal -> 17
            isSondha -> 18
            isRat -> 22
            else -> 8
        }
        if (parsedHour == null) {
            parsedMinute = when {
                isBhor -> 15
                isSondha -> 30
                else -> 0
            }
        }

        if (hasPm && hour24 in 1..11) {
            hour24 += 12
        } else if (hasAm && hour24 == 12) {
            hour24 = 0
        } else {
            when {
                isDupur && hour24 in 1..5 -> hour24 += 12
                isBikal && hour24 in 1..6 -> hour24 += 12
                isSondha && hour24 in 5..8 -> hour24 += 12
                isRat && hour24 in 7..11 -> hour24 += 12
                isRat && hour24 == 12 -> hour24 = 0
            }
        }
        hour24 = hour24.coerceIn(0, 23)

        val cleanedLabel = text
            .replace(Regex("\\d{1,2}[:.]\\d{1,2}"), " ")
            .replace(Regex("\\d{1,2}\\s*(?:টায়|টায়|টা|tay|ta|baje|বাজে)(?:\\s*\\d{1,2})?"), " ")
            .replace(Regex("\\b\\d{1,2}\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(
                Regex(
                    "(?i)\\b(set|an|a|the|for|at|on|today|tomorrow|alarm|alam|elam|alerm|reminder|ekta|akta|amr|amar|kal|kalke|ajk|ajke|porshu|sokal|shokal|dupur|duour|bikal|bikel|sondha|shondha|rat|raat|bhor|morning|noon|afternoon|evening|night|koro|kore|dao|daw|ache|ase|er|jonno|e|te|mone|koriye|dio|diyo|please|humu)\\b"
                ),
                " "
            )
            .replace(
                Regex("(একটা|অ্যালার্ম|এলার্ম|এলাম|রিমাইন্ডার|সেট|করো|করে|দাও|দিও|আমার|আজকে|আজ|কালকে|কাল|আগামীকাল|পরশু|ভোরে|ভোর|সকালে|সকাল|দুপুরে|দুপুর|বিকেলে|বিকেল|সন্ধ্যায়|সন্ধ্যা|রাতে|রাত|আছে|হবে|মনে|করিয়ে|জন্য|সময়|সময়|সাড়ে|টায়|টায়|টা|বাজে|এর)"),
                " "
            )
            .replace(Regex("[\\s,:;-]+"), " ")
            .trim()

        val finalLabel = cleanedLabel.ifBlank {
            when {
                isSokal || isBhor -> if (rawText.any { it in '\u0980'..'\u09FF' }) "সকালের কাজ" else "Morning Alarm"
                isDupur -> if (rawText.any { it in '\u0980'..'\u09FF' }) "দুপুরের কাজ" else "Afternoon Task"
                isBikal || isSondha -> if (rawText.any { it in '\u0980'..'\u09FF' }) "সন্ধ্যার কাজ" else "Evening Task"
                else -> "HUMU Task"
            }
        }

        return ParsedAlarmTask(
            hour = hour24,
            minute = parsedMinute,
            dayOffset = dayOffset,
            label = finalLabel
        )
    }

    private fun extractTimerSeconds(lower: String): Int? {
        if ("timer" !in lower && "টাইমার" !in lower) return null
        val minMatch = Regex("(\\d+)\\s*(?:min|minute|minutes|মিনিট)").find(lower)
        if (minMatch != null) {
            return (minMatch.groupValues[1].toIntOrNull() ?: 1) * 60
        }
        val secMatch = Regex("(\\d+)\\s*(?:sec|second|seconds|সেকেন্ড)").find(lower)
        if (secMatch != null) {
            return secMatch.groupValues[1].toIntOrNull() ?: 30
        }
        return null
    }

    private fun extractAppToOpen(lower: String): String? {
        val openPrefixes = listOf("open ", "launch ", "start ", "kholo ", "chalu koro ")
        for (prefix in openPrefixes) {
            if (lower.startsWith(prefix)) {
                return lower.removePrefix(prefix).trim().takeIf { it.isNotBlank() }
            }
        }
        val banglaSuffixes = listOf(" খোলো", " খুলো", " ওপেন করো", " চালু করো", " kholo", " open koro", " open")
        for (suffix in banglaSuffixes) {
            if (lower.endsWith(suffix)) {
                return lower.removeSuffix(suffix).trim().takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun extractMessageCommand(text: String): Triple<String, String, Boolean>? {
        val lower = text.lowercase()
        val isWa = lower.contains("whatsapp") || lower.contains("হোয়াটসঅ্যাপ")
        val hasMsgKeyword = lower.contains("message") || lower.contains("msg") || lower.contains("মেসেজ") || lower.contains("sms")
        if (!hasMsgKeyword) return null

        val cleaned = text
            .replace(Regex("(?i)(send|whatsapp|sms|message|msg|pathaw|দাও|পাঠাও|করো|মেসেজ|হোয়াটসঅ্যাপ)"), " ")
            .trim()
        val parts = cleaned.split(Regex("(?i)\\b(to|saying|je|ke)\\b|:|-"), limit = 2)
        val recipient = parts.firstOrNull()?.trim().orEmpty()
        val body = parts.getOrNull(1)?.trim().orEmpty()
        return Triple(recipient, body, isWa)
    }

    private fun extractCallTarget(lower: String): String? {
        return when {
            lower.startsWith("call ") -> lower.removePrefix("call ").trim().takeIf { it.isNotBlank() }
            lower.endsWith(" ke call daw") -> lower.removeSuffix(" ke call daw").trim()
            lower.endsWith(" কে কল দাও") -> lower.removeSuffix(" কে কল দাও").trim()
            else -> null
        }
    }

    private fun extractSongToPlay(text: String): Pair<String, String>? {
        val lower = text.lowercase()
        val hasPlayIntent = matchesAny(lower, "play", "chalao", "chalaw", "চালাও", "বাজাও", "শোনাও", "listen")
        // Do NOT hijack conversational questions like "এই গানের নাম কি?" or "তুমি কি গান পারো?"
        if (isInformationalQuestion(lower) && !hasPlayIntent) {
            return null
        }

        val hasYoutube = lower.contains("youtube") || lower.contains("ইউটিউব")
        val hasSpotify = lower.contains("spotify") || lower.contains("স্পটিফাই")
        val preferredApp = when {
            lower.contains("youtube music") || lower.contains("yt music") -> "yt music"
            hasYoutube -> "youtube"
            hasSpotify -> "spotify"
            else -> ""
        }

        val hasSongKeyword = matchesAny(lower, "song", "music", "gaan", "gan", "গান")

        if (!hasPlayIntent || (!hasSongKeyword && !hasYoutube && !hasSpotify)) {
            if (!(hasSongKeyword && matchesAny(lower, "play", "chalao", "chalaw", "চালাও", "বাজাও", "শোনাও"))) {
                return null
            }
        }

        if (lower in setOf("play song", "play music", "গান চালাও", "একটা গান চালাও", "গান শোনাও", "youtube e gaan chalao", "youtube song play koro")) {
            return "" to preferredApp
        }

        val cleaned = text
            .replace(Regex("(?i)\\b(on|in|from|at)?\\s*(youtube music|yt music|youtube|spotify)\\b"), " ")
            .replace(Regex("(ইউটিউবে|ইউটিউব এ|স্পটিফাইতে)"), " ")
            .replace(Regex("(?i)\\b(play|song|music|gaan|gan|chalao|chalaw|koro|please|ekta)\\b"), " ")
            .replace(Regex("(একটা|গান|চালাও|বাজাও|শোনাও|করে|দাও)"), " ")
            .replace(Regex("(?i)^[\\s,:;-]+|[\\s,:;-]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isNotBlank()) {
            return cleaned to preferredApp
        }
        return if (hasSongKeyword || hasYoutube || hasSpotify) "" to preferredApp else null
    }

    private fun extractMapsQuery(text: String): Pair<String, Boolean>? {
        val lower = text.lowercase()
        val mentionsMap = matchesAny(lower, "map", "maps", "ম্যাপ", "ম্যাপে", "navigate", "direction", "গুগল ম্যাপ") ||
            (matchesAny(lower, "rasta", "রাস্তা") && matchesAny(lower, "connect", "dekhao", "dekhaw", "দেখাও", "কানেক্ট", "নিয়ে যাও", "ম্যাপ"))
        if (!mentionsMap) return null

        val isNav = matchesAny(lower, "connect", "navigate", "direction", "rasta", "রাস্তা", "route", "কানেক্ট", "নিয়ে যাও")
        val hasOpenIntent = matchesAny(lower, "open", "show", "dekhao", "dekhaw", "দেখাও", "খোলো", "খুলো", "connect", "navigate", "কানেক্ট", "নিয়ে যাও")
        if (isInformationalQuestion(lower) && !hasOpenIntent) return null

        val cleaned = text
            .replace(Regex("(?i)\\b(google maps|google map|maps|map|location|connect|navigate|directions|direction|route|rasta|dekhao|dekhaw|koro|open|show|in|on|to|for|at|e|er|te)\\b"), " ")
            .replace(Regex("(গুগল ম্যাপে|ম্যাপে|ম্যাপ|লোকেশন|রাস্তা|দেখাও|কানেক্ট|করো|খোলো|খুলো|যাও)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isBlank() && !isNav && !lower.contains("open") && !lower.contains("খোলো") && !lower.contains("খুলো")) {
            return null
        }
        return cleaned to isNav
    }

    private fun extractWebsiteUrl(text: String): String? {
        val domainMatch = Regex("\\b([a-zA-Z0-9-]+\\.(?:com|org|net|bd|io|ai|gov|edu|info)(?:/[^\\s]*)?)\\b", RegexOption.IGNORE_CASE)
            .find(text)
        if (domainMatch != null) {
            return domainMatch.groupValues[1]
        }
        return null
    }

    private fun extractTypeText(text: String): String? {
        val lower = text.lowercase()
        val prefixes = listOf("type ", "write ", "likho ", "likhe dao ", "লিখো ", "লিখে দাও ")
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                return text.substring(p.length).trim().takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun isInformationalQuestion(lower: String): Boolean {
        if (lower.contains("?")) return true
        val questionWords = listOf(
            "কেন", "কিভাবে", "কীভাবে", "কখন", "কোথায়", "কী ", " কি ", "কেমন", "বলো তো", "মানে কি", "মানে কী",
            "কোনটা", "কতটুকু", "কারণ", "keno", "kivabe", "kibhabe", "kokhon", "kothay",
            "what ", "why ", "how ", "who ", "when ", "where ", "which ", "explain", "tell me about", "meaning"
        )
        return questionWords.any { lower.contains(it) || lower.startsWith(it.trim()) }
    }

    private fun matchesAny(text: String, vararg phrases: String): Boolean {
        return phrases.any { phrase ->
            val isShortAscii = phrase.all { it.code < 128 } && !phrase.contains(' ')
            if (isShortAscii) {
                Regex("(?i)(?:^|\\s|[,.:;!?])${Regex.escape(phrase)}(?=$|\\s|[,.:;!?])")
                    .containsMatchIn(text)
            } else {
                text.contains(phrase)
            }
        }
    }
}
