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
    val action: HumuAction? = null,
    val engineLabel: String
)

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

        // 1. Scroll & Gesture Controls
        when {
            matchesAny(lower, "scroll down", "niche scroll", "niche jao", "নিচে যাও", "স্ক্রল ডাউন", "নিচে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "জি বস, নিচে স্ক্রল করে দিলাম।" else "Scrolling down for you, $firstName.",
                    action = HumuAction("scroll_down"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "scroll up", "upore scroll", "upore jao", "উপরে যাও", "স্ক্রল আপ", "উপরে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "জি বস, উপরে স্ক্রল করেছি।" else "Scrolling up, $firstName.",
                    action = HumuAction("scroll_up"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "scroll left", "bame scroll", "বামে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "বামে স্ক্রল করেছি।" else "Swiped left.",
                    action = HumuAction("scroll_left"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "scroll right", "dane scroll", "ডানে স্ক্রল") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ডানে স্ক্রল করেছি।" else "Swiped right.",
                    action = HumuAction("scroll_right"),
                    engineLabel = "Offline Engine"
                )
            }
        }

        // 2. Global Navigation
        when {
            matchesAny(lower, "go back", "back koro", "pichone jao", "ব্যাক করো", "পিছনে যাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "আগের স্ক্রিনে ফিরে গেলাম।" else "Going back.",
                    action = HumuAction("back"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "go home", "home screen", "হোম স্ক্রিন", "হোমে যাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "হোম স্ক্রিনে নিয়ে এসেছি।" else "Going to home screen.",
                    action = HumuAction("home"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "recent apps", "recents", "রিসেন্ট অ্যাপ") -> {
                return HumuBrainResult(
                    reply = if (useBn) "রিসেন্ট অ্যাপস দেখাচ্ছি।" else "Opening recent apps.",
                    action = HumuAction("recents"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "notification", "নোটিফিকেশন") -> {
                return HumuBrainResult(
                    reply = if (useBn) "নোটিফিকেশন প্যানেল নামিয়েছি।" else "Opening notifications.",
                    action = HumuAction("notifications"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "screenshot", "স্ক্রিনশট") -> {
                return HumuBrainResult(
                    reply = if (useBn) "স্ক্রিনশট নিচ্ছি বস!" else "Taking a screenshot now.",
                    action = HumuAction("screenshot"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "read screen", "read this", "read message", "screen poro", "message poro", "ki ache screen", "ki lekha", "স্ক্রিন পড়ো", "মেসেজ পড়ো", "পড়ে শোনাও", "স্ক্রিনে কি আছে", "স্ক্রিনে কী আছে", "কী লেখা") -> {
                return HumuBrainResult(
                    reply = if (useBn) "দেখছি স্ক্রিনে কী আছে..." else "Reading what's on your screen...",
                    action = HumuAction("read_screen"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "lock screen", "phone lock", "লক করো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ফোন লক করে দিচ্ছি।" else "Locking the screen.",
                    action = HumuAction("lock_screen"),
                    engineLabel = "Offline Engine"
                )
            }
        }

        // 3. Hardware & System Controls
        when {
            matchesAny(lower, "flashlight on", "torch on", "light on", "টর্চ অন", "লাইট জ্বালাও", "ফ্ল্যাশলাইট অন") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ফ্ল্যাশলাইট জ্বালিয়ে দিয়েছি বস।" else "Flashlight turned on.",
                    action = HumuAction("torch_on"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "flashlight off", "torch off", "light off", "টর্চ অফ", "লাইট বন্ধ", "ফ্ল্যাশলাইট অফ") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ফ্ল্যাশলাইট বন্ধ করে দিয়েছি।" else "Flashlight turned off.",
                    action = HumuAction("torch_off"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "volume up", "sound baraw", "ভলিউম বাড়াও", "সাউন্ড বাড়াও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "সাউন্ড বাড়িয়ে দিলাম।" else "Volume increased.",
                    action = HumuAction("volume_up"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "volume down", "sound komaw", "ভলিউম কমাও", "সাউন্ড কমাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "সাউন্ড কমিয়ে দিলাম।" else "Volume lowered.",
                    action = HumuAction("volume_down"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "mute", "silent koro", "মিউট করো", "সাইলেন্ট") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ফোন মিউট করে দিয়েছি।" else "Phone muted.",
                    action = HumuAction("volume_mute"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "wifi", "ওয়াইফাই", "internet setting") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ওয়াইফাই সেটিংস খুলে দিলাম।" else "Opening Wi-Fi settings.",
                    action = HumuAction("settings_panel", "wifi"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "bluetooth", "ব্লুটুথ") -> {
                return HumuBrainResult(
                    reply = if (useBn) "ব্লুটুথ সেটিংস খুলে দিচ্ছি।" else "Opening Bluetooth settings.",
                    action = HumuAction("settings_panel", "bluetooth"),
                    engineLabel = "Offline Engine"
                )
            }
        }

        // 3.5 Music / Song Play & Change Controls
        when {
            matchesAny(lower, "next song", "change song", "skip song", "porer gaan", "gaan change", "গান পাল্টাও", "নেক্সট গান", "পরের গান", "চেঞ্জ করো") -> {
                return HumuBrainResult(
                    reply = if (useBn) "পরবর্তী গান চালু করে দিচ্ছি।" else "Skipping to the next song.",
                    action = HumuAction("media_control", "", "next"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "previous song", "prev song", "ager gaan", "আগের গান") -> {
                return HumuBrainResult(
                    reply = if (useBn) "আগের গান চালু করছি।" else "Going back to the previous song.",
                    action = HumuAction("media_control", "", "previous"),
                    engineLabel = "Offline Engine"
                )
            }
            matchesAny(lower, "pause song", "pause music", "stop music", "gaan bondho", "গান বন্ধ", "গান থামাও") -> {
                return HumuBrainResult(
                    reply = if (useBn) "গান থামিয়ে দিয়েছি।" else "Paused the music.",
                    action = HumuAction("media_control", "", "pause"),
                    engineLabel = "Offline Engine"
                )
            }
        }
        extractSongToPlay(text)?.let { songQuery ->
            return HumuBrainResult(
                reply = if (useBn) "জি $firstName বস, '$songQuery' গান চালু করছি।" else "Playing $songQuery for you, $firstName.",
                action = HumuAction("play_song", songQuery),
                engineLabel = "Offline Engine"
            )
        }

        // 3.8 Website & Typing Commands
        extractWebsiteUrl(text)?.let { url ->
            return HumuBrainResult(
                reply = if (useBn) "$url ওয়েবসাইট খুলে দিচ্ছি।" else "Opening $url.",
                action = HumuAction("open_website", url),
                engineLabel = "Offline Engine"
            )
        }
        extractTypeText(text)?.let { toType ->
            return HumuBrainResult(
                reply = if (useBn) "'$toType' লিখে দিয়েছি।" else "Typed '$toType'.",
                action = HumuAction("type_text", toType, "submit"),
                engineLabel = "Offline Engine"
            )
        }

        // 4. Open App patterns ("open X", "X kholo", "X চালু করো")
        extractAppToOpen(lower)?.let { appName ->
            return HumuBrainResult(
                reply = if (useBn) "জি $firstName বস, $appName খুলে দিচ্ছি।" else "Opening $appName for you, $firstName.",
                action = HumuAction("open_app", appName),
                engineLabel = "Offline Engine"
            )
        }

        // 5. Send Message patterns
        extractMessageCommand(text)?.let { (recipient, body, isWa) ->
            return HumuBrainResult(
                reply = if (useBn) "$recipient-কে মেসেজ পাঠানোর জন্য তৈরি করছি।" else "Preparing message for $recipient.",
                action = HumuAction(if (isWa) "send_whatsapp" else "send_sms", recipient, body),
                engineLabel = "Offline Engine"
            )
        }

        // 6. Call patterns
        extractCallTarget(lower)?.let { target ->
            return HumuBrainResult(
                reply = if (useBn) "$target-কে কল করার ডায়ালার খুলছি।" else "Opening dialer for $target.",
                action = HumuAction("dial", target),
                engineLabel = "Offline Engine"
            )
        }

        // 7. Tap text pattern
        if (lower.startsWith("tap ") || lower.startsWith("click ")) {
            val target = text.substringAfter(" ").trim()
            if (target.isNotBlank()) {
                return HumuBrainResult(
                    reply = if (useBn) "$target-এ ট্যাপ করছি।" else "Tapping $target.",
                    action = HumuAction("tap_text", target),
                    engineLabel = "Offline Engine"
                )
            }
        }

        if (!forceConversationalFallback) return null

        // 8. Offline Conversational & Boss Rakib Mahmud Care Responses
        return buildOfflineChatReply(lower, firstName, useBn)
    }

    private fun buildOfflineChatReply(lower: String, firstName: String, useBn: Boolean): HumuBrainResult {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val timeGreetingBn = when (hour) {
            in 5..11 -> "শুভ সকাল"
            in 12..16 -> "শুভ দুপুর"
            in 17..20 -> "শুভ সন্ধ্যা"
            else -> "শুভ রাত্রি"
        }

        val reply = when {
            matchesAny(lower, "kemon acho", "kemon aso", "how are you", "কেমন আছো", "কেমন আছেন") -> {
                if (useBn) {
                    "আমি একদম ভালো আছি $firstName বস! আপনি কেমন আছেন? আজকে আপনার দিনটা কেমন যাচ্ছে? কোনো কাজ থাকলে আমাকে বলুন।"
                } else {
                    "I'm doing wonderful, $firstName! More importantly, how are you feeling today? Tell me what you need!"
                }
            }
            matchesAny(lower, "assalamu", "salam", "hi", "hello", "hey", "humu", "হ্যালো", "হাই", "সালাম") -> {
                if (useBn) {
                    "ওয়ালাইকুম আসসালাম, $timeGreetingBn $firstName বস! আমি হুমু আপনার সাথেই আছি। বলুন এখন আপনার কী সাহায্য করতে পারি?"
                } else {
                    "Hello $firstName Boss! HUMU is right here with you. How can I help you right now?"
                }
            }
            matchesAny(lower, "time", "koyta baje", "সময়", "কয়টা বাজে") -> {
                val cal = Calendar.getInstance()
                val timeStr = String.format("%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
                if (useBn) "এখন সময় $timeStr, $firstName বস।" else "It's currently $timeStr, $firstName."
            }
            matchesAny(lower, "amar nam", "my name", "who am i", "boss", "আমার নাম", "আমি কে") -> {
                if (useBn) {
                    "আপনি আমার প্রিয় বস রাকিব মাহমুদ! বাংলাদেশ থেকে আমার একমাত্র বস। সবসময় আপনার খেয়াল রাখাই আমার কাজ।"
                } else {
                    "You are my boss, Rakib Mahmud from Bangladesh! I'm always here looking out for you."
                }
            }
            matchesAny(lower, "khawa", "eat", "tired", "klanto", "খাওয়া", "ক্লান্ত", "মন খারাপ") -> {
                if (useBn) {
                    "বস রাকিব, নিজের শরীরের যত্ন নেওয়া কিন্তু সবচেয়ে জরুরি! সময়মতো খাবার আর পানি খেয়ে একটু বিশ্রাম নিন। আমি পাশে আছি।"
                } else {
                    "Please take care of yourself, $firstName! Drink some water, eat well, and take a breather. I've got your back."
                }
            }
            else -> {
                if (useBn) {
                    "আমি অফলাইন মোডে আছি বস রাকিব, তবুও আপনার ফোনের সব কমান্ড—যেমন স্ক্রল করা, অ্যাপ খোলা, টর্চ অন করা, মেসেজ পাঠানো বা কল করা—সবই করতে পারব। অনলাইন হলে পুরো Gemini বা Groq ব্রেন দিয়ে কথা বলব!"
                } else {
                    "I'm currently in Offline Mode, $firstName, so I can still open apps, scroll your screen, toggle flashlight, or send messages. Connect online for full Gemini or Groq conversations!"
                }
            }
        }
        return HumuBrainResult(reply = reply, action = null, engineLabel = "Offline Brain")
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

    private fun extractSongToPlay(text: String): String? {
        val lower = text.lowercase()
        val prefixes = listOf("play song ", "play music ", "play ", "gaan chalao ", "গান চালাও ")
        for (p in prefixes) {
            if (lower.startsWith(p)) {
                val query = text.substring(p.length).trim()
                if (query.isNotBlank() && ("song" in lower || "music" in lower || "gaan" in lower || "গান" in lower || p == "play song " || p == "play music ")) {
                    return query
                }
            }
        }
        if (lower == "play song" || lower == "play music" || lower == "গান চালাও" || lower == "একটা গান চালাও") {
            return ""
        }
        val bnMatch = Regex("(?i)^(.+?)\\s*(গান চালাও|gaan chalao|song play koro)$").find(text.trim())
        if (bnMatch != null) {
            return bnMatch.groupValues[1].trim()
        }
        return null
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

    private fun matchesAny(text: String, vararg phrases: String): Boolean =
        phrases.any { text.contains(it) }
}
