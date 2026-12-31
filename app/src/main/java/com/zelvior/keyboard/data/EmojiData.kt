package com.zelvior.keyboard.data

/**
 * Self-contained emoji catalogue.
 *
 * Emojis are stored as Unicode text (so any receiving app renders them),
 * while the picker draws them from bundled image/font assets when present
 * (see tools/fetch_emoji_assets.py). That is what lets brand-new emojis
 * appear inside the picker even on old Android versions whose system
 * emoji font predates them.
 */
data class EmojiEntry(
    val emoji: String,
    val keywords: String = "",
    val skinToneCapable: Boolean = false
)

object EmojiData {

    val categoryNames: List<String> = listOf(
        "Frequently Used",
        "Smileys & People",
        "Animals & Nature",
        "Food & Drink",
        "Activities",
        "Travel & Places",
        "Objects",
        "Symbols",
        "Flags",
        "Latest"
    )

    // Tokens are space-separated emojis. Multi-codepoint sequences
    // (flags, ZWJ families/professions, keycaps) contain no spaces.

    private const val SMILEYS =
        "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 🫠 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🫡 🤭 🫢 🫣 🤔 🫥 😐 🙄 😑 😶 🫨 🙄 😬 🫨 🥴 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 😵‍💫 🤯 🤠 🥳 🥸 😎 🤓 🧐 😕 🫤 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 🫩 🥹 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 ☠️ 💩 🤡 👹 👺 👻 👽 👾 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾"

    private const val PEOPLE =
        "👋 🤚 🖐️ ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 🦾 🦿 🦵 🦶 👂 🦻 👃 🧠 🫀 🫁 🦷 🦴 👀 👁️ 👅 👄 🫦 🧒 👦 👧 👨 👩 🧑 👱 👴 👵 👲 👳 🧕 👮 👷 💂 🕵️ 👩‍⚕️ 👨‍⚕️ 👩‍🎓 👨‍🎓 👩‍🏫 👨‍🏫 👩‍💻 👨‍💻 👩‍🍳 👨‍🍳 👩‍🔧 👨‍🔧 👩‍🌾 👨‍🌾 👩‍🚀 👨‍🚀 🧑‍🚀 👩‍🚒 👨‍🚒 👩‍⚖️ 👨‍⚖️ 👩‍✈️ 👨‍✈️ 🦸 🦹 🧙 🧚 🧛 🧜 🧝 🧞 🧟 👶"

    private const val ANIMALS =
        "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐻‍❄️ 🐨 🐯 🦁 🐮 🐷 🐽 🐸 🐵 🙈 🙉 🙊 🐒 🐔 🐧 🐦 🐤 🐣 🐥 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🪱 🐛 🦋 🐌 🐞 🐜 🦟 🦗 🕷️ 🕸️ 🦂 🐢 🐍 🦎 🦖 🦕 🐙 🦑 🦐 🦞 🦀 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🫎 🪿 🐾 🌵 🎄 🌲 🌳 🌴 🌱 🌿 ☘️ 🍀 🎋 🍃 🍂 🍁 🍄 🪾 🌾 💐 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌜 🌚 🌕 🌖 🌗 🌘 🌑 🌒 🌓 🌔 🌍 🌎 🌏 🌐 💫 ⭐ 🌟 ✨ ⚡ 🔥 💥 ☄️ 🌈 ☀️ 🌤️ ⛈️ 🌩️ 🌧️ 🌦️ 🌥️ 🌨️ ❄️ ☃️ ⛄ 🌬️ 💨 🌪️ 🌫️ 🌊"

    private const val FOOD =
        "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶️ 🫑 🌽 🥕 🫒 🧄 🧅 🥔 🍠 🥐 🥯 🍞 🥖 🥨 🧀 🥚 🍳 🧈 🥞 🧇 🥓 🥩 🍗 🍖 🦴 🌭 🍔 🍟 🍕 🫓 🥪 🥙 🌮 🌯 🫔 🥗 🥘 🫕 🥫 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🦪 🍤 🍚 🍘 🍥 🥠 🥮 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🌰 🥜 🍯 🥛 🍼 ☕ 🍵 🧃 🥤 🧋 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🧉 🍾 🥄 🍴 🍽️ 🥣 🥡 🫙"

    private const val ACTIVITIES =
        "⚽ 🏀 🏈 ⚾ 🥎 🎾 🏐 🏉 🎱 🪀 🏓 🏸 🥅 🏒 🏑 🥍 🏏 🥅 🪝 🏹 🎣 🤿 🛶 🎿 ⛷️ 🏂 🪂 🏋️ 🤼 🤸 ⛹️ 🤺 🤾 🏇 🧘 🏊 🤽 🚣 🧗 🚴 🚵 🏆 🥇 🥈 🥉 🏅 🎖️ 🏵️ 🎗️ 🎫 🎟️ 🎪 🤹 🎭 🩰 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎻 🪕 🎺 🎷 🎸 🪗 🎰 🎲 🧩 🧸 ♟️ 🎯 🎳 🪁 🪃 🪆 🎮 👾 🕹️ 🎲"

    private const val TRAVEL =
        "🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚐 🛻 🚚 🚛 🚜 🏍️ 🛵 🚲 🛴 🛹 🚏 🛣️ 🛤️ 🚦 🚥 🛑 ⛽ 🚨 🚧 ⚓ 🛶 🚤 🛥️ 🛳️ ⛴️ 🚢 ✈️ 🛩️ 🛫 🛬 🪂 💺 🚁 🚟 🚠 🚡 🚃 🚋 🚞 🚝 🚄 🚅 🚈 🚂 🚆 🚇 🚊 🚉 🚀 🛸 🚁 🛎️ 🧳 ⌛ ⏳ ⌚ ⏰ ⏱️ ⏲️ 🕰️ 🗺️ 🧭 🏔️ 🏜️ 🏝️ 🏖️ 🏕️ ⛺ 🏠 🏡 🏘️ 🏙️ 🌇 🌆 🏞️ 🌉 🌃 🗽 🗼 🏰 🏯 🏟️ 🎢 🎡 🎠 ⛲ ⛩️ 🛕 🕌 🕍 ⛪ 💒 🏥 🏪 🏫 🏢 🏬 🏦 🏨 💺 🛏️ 🚿 🛁 🚽"

    private const val OBJECTS =
        "📱 ☎️ 📞 📟 📠 🔋 🪫 🔌 💻 🖥️ 🖨️ ⌨️ 🖱️ 🖲️ 🕹️ 💽 💾 💿 📀 📼 📷 📸 📹 🎥 📽️ 🎞️ 📞 ☎️ 📟 💡 🔦 🏮 🪔 📕 📖 📗 📘 📙 📚 📓 📔 📒 📑 📜 📄 📃 📑 🔖 🏷️ 💰 💴 💵 💶 💷 🪙 💳 🧾 💹 ✉️ 📧 📨 📩 📤 📥 📦 📫 📬 📭 📮 🗳️ ✏️ ✒️ 🖋️ 🖊️ 🖍️ 📏 📐 ✂️ 🗃️ 🗄️ 🗑️ 🔒 🔓 🔐 🔑 🗝️ 🔨 🪓 ⚒️ 🛠️ ⛏️ 🔧 🔩 ⚙️ 🧲 🧪 🧫 🧬 🧼 🧹 🧺 🧴 🧻 🚿 🛁 🧽 🧹 🪣 🧯 🛒 🚬 ⚰️ 🪦 ⚱️ 🧭 🏺 🔮 📿 🧿 💈 ⚗️ 🔭 🔬 🕳️ 🩹 🩺 💊 💉 🩸 🧬 🦠 🧫 🩻 🛡️ 🚬 🔫 🧨 🎈 🎉 🎊 🎁 🪅 🏮 🪔 🧧 🎎 🏮"

    private const val SYMBOLS =
        "❤️ 🧡 💛 💚 💙 💜 🩵 🩷 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ☮️ ✝️ ☪️ 🕉️ ☸️ ✡️ 🔯 🕎 ☯️ ☦️ 🛐 ⛎ ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ 🆔 ⚛️ 🈲 🈳 🈶 🈚 🈸 🈺 🈷️ ✨ ❌ ⭕ 🛑 ⛔ 📛 🚫 💯 💢 ♨️ 🚷 🚯 🚳 🚱 🔞 📵 🚭 ❗ ❓ ❕ ❔ ‼️ ⁉️ 🔅 🔆 〽️ ⚠️ 🚸 🔱 ⚜️ 🔰 ♻️ ✅ 🈯 💹 ❎ 🌐 💠 ⭕ 🌀 💤 🏧 🚾 ♿ 🅿️ 🈁 🛂 🛃 🛄 🛅 🎦 📶 🈁 🔣 ℹ️ 🔤 🔡 🔠 🆖 🆗 🆙 🆕 🆓 🆚 🎦 ➡️ ⬆️ ⬇️ ⬅️ ↩️ ↪️ ⏫ ⏬ ⏭️ ⏮️ ⏯️ ⏩ ⏪ ⏸️ ⏹️ ⏏️ 🔼 🔽 ⏭️ ▶️ ⏸️ 🔀 🔁 🔂 ◀️ ⏪ 🔄 🔙 🔚 🔛 🔜 🔝 🛐"

    private const val FLAGS =
        "🏳️ 🏴 🚩 🏁 🇵🇰 🇮🇳 🇧🇩 🇱🇰 🇦🇫 🇺🇸 🇬🇧 🇨🇦 🇦🇺 🇳🇿 🇯🇵 🇰🇷 🇨🇳 🇹🇼 🇭🇰 🇸🇬 🇲🇾 🇮🇩 🇹🇭 🇻🇳 🇵🇭 🇦🇪 🇸🇦 🇶🇦 🇰🇼 🇮🇶 🇮🇷 🇹🇷 🇪🇬 🇳🇬 🇰🇪 🇿🇦 🇫🇷 🇩🇪 🇮🇹 🇪🇸 🇵🇹 🇳🇱 🇨🇭 🇸🇪 🇳🇴 🇩🇰 🇫🇮 🇵🇱 🇺🇦 🏴‍☠️"

    /** Newer additions (Unicode 14/15/15.1 and selected 16.0). */
    private const val LATEST =
        "🫠 🫥 🫡 🤫 🫣 🫢 🫤 🫨 🥹 🫎 🪿 🩷 🩵 🫘 🫛 🫚 🪭 🫏 🫍 🫎 🪾 🫩 🫟 🫆 🪏 🪯 🐦‍🔥 🐦‍⬛ 🍋‍🟩 🍄‍🟫 ⛓️‍💥 🙂‍↔️ 🙂‍↕️ 😶‍🌫️ 😮‍💨 😵‍💫 🫥 🫠 🫨 🫡 🫣 🫢 🤗 🫠 🫥"

    private val SKIN_TONE_BASES: Set<String> = setOf(
        "👋", "🤚", "🖐️", "✋", "🖖", "👌", "🤌", "🤏", "✌️", "🤞",
        "🫰", "🤟", "🤘", "🤙", "👈", "👉", "👆", "👇", "☝️", "👍",
        "👎", "✊", "👊", "🤛", "🤜", "👏", "🙌", "👐", "🤲", "🤝",
        "🙏", "✍️", "💅", "🤳", "💪", "🦾", "🦿", "🦵", "🦶", "👂",
        "🦻", "👃", "👶", "🧒", "👦", "👧", "👨", "👩", "🧑", "👱",
        "👴", "👵", "👲", "👳", "🧕", "👮", "👷", "💂", "🕵️",
        "👩‍⚕️", "👨‍⚕️", "👩‍🎓", "👨‍🎓", "👩‍🏫", "👨‍🏫",
        "👩‍💻", "👨‍💻", "👩‍🍳", "👨‍🍳", "👩‍🔧", "👨‍🔧",
        "👩‍🌾", "👨‍🌾", "👩‍🚀", "👨‍🚀", "🧑‍🚀", "👩‍🚒",
        "👨‍🚒", "👩‍⚖️", "👨‍⚖️", "👩‍✈️", "👨‍✈️", "🦸", "🦹",
        "🧙", "🧚", "🧛", "🧜", "🧝", "🧞", "🧟"
    )

    private val KEYWORDS: Map<String, String> = mapOf(
        "😀" to "grin happy smile face",
        "😂" to "joy laugh tears funny haha",
        "🤣" to "rofl rolling laugh tears",
        "😍" to "heart eyes love smile",
        "😎" to "cool sunglasses smile",
        "🥹" to "holding back tears touched grateful",
        "🫠" to "melting face hot embarrassed",
        "😴" to "sleeping tired zzz",
        "😷" to "mask sick ill doctor",
        "🤔" to "thinking hmm ponder",
        "😭" to "cry loudly tears sob",
        "😡" to "angry mad rage",
        "💀" to "skull dead death",
        "👍" to "thumbs up yes good like ok",
        "👎" to "thumbs down no bad dislike",
        "👏" to "clap applaud hands congratulations",
        "🙏" to "pray thanks please fold hands namaste",
        "🔥" to "fire hot lit flame",
        "❤️" to "red heart love",
        "🩷" to "pink heart love",
        "💯" to "hundred points perfect score",
        "🎉" to "party confetti celebration tada",
        "🎂" to "birthday cake",
        "🍕" to "pizza",
        "🍔" to "burger hamburger",
        "☕" to "coffee tea hot drink",
        "🍺" to "beer",
        "⚽" to "football soccer ball",
        "🚗" to "car automobile",
        "✈️" to "airplane flight travel",
        "🏠" to "house home",
        "📱" to "phone mobile smartphone",
        "💡" to "idea light bulb",
        "⭐" to "star",
        "🌙" to "moon night crescent",
        "☀️" to "sun sunny weather",
        "🐶" to "dog puppy",
        "🐱" to "cat kitten",
        "🦁" to "lion",
        "🐼" to "panda bear",
        "🇵🇰" to "pakistan flag",
        "🇮🇳" to "india flag",
        "🇺🇸" to "usa america flag united states",
        "🫩" to "face bags under eyes tired",
        "🫟" to "splatter splat",
        "🫆" to "fingerprint",
        "🪏" to "shovel dig",
        "🪯" to "harp",
        "🪾" to "leafless tree dead tree",
        "🐦‍🔥" to "phoenix bird fire rising",
        "🍋‍🟩" to "lime",
        "🍄‍🟫" to "brown mushroom",
        "🫚" to "ginger root",
        "🫎" to "moose",
        "🪿" to "goose bird"
    )

    private fun parse(tokens: String): List<EmojiEntry> =
        tokens.split(' ').filter { it.isNotBlank() }.map { token ->
            EmojiEntry(
                emoji = token,
                keywords = KEYWORDS[token] ?: "",
                skinToneCapable = token in SKIN_TONE_BASES
            )
        }.distinctBy { it.emoji }

    /** All static categories (index 0, Frequently Used, is filled at runtime). */
    val categories: List<Pair<String, List<EmojiEntry>>> = listOf(
        categoryNames[0] to emptyList(),
        categoryNames[1] to (parse(SMILEYS) + parse(PEOPLE)).distinctBy { it.emoji },
        categoryNames[2] to parse(ANIMALS),
        categoryNames[3] to parse(FOOD),
        categoryNames[4] to parse(ACTIVITIES),
        categoryNames[5] to parse(TRAVEL),
        categoryNames[6] to parse(OBJECTS),
        categoryNames[7] to parse(SYMBOLS),
        categoryNames[8] to parse(FLAGS),
        categoryNames[9] to parse(LATEST)
    )

    fun search(query: String): List<EmojiEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<EmojiEntry>()
        for ((_, entries) in categories) {
            for (entry in entries) {
                if (entry.emoji == q ||
                    entry.keywords.contains(q) ||
                    q in entry.emoji
                ) {
                    out.add(entry)
                }
            }
        }
        return out.distinctBy { it.emoji }
    }

    /** Twemoji-style asset file name for an emoji, e.g. "1f600.png". */
    fun emojiFileName(emoji: String): String {
        val builder = StringBuilder()
        var i = 0
        var first = true
        while (i < emoji.length) {
            val cp = Character.codePointAt(emoji, i)
            if (!first) builder.append('-')
            builder.append(Integer.toHexString(cp))
            first = false
            i += Character.charCount(cp)
        }
        return builder.toString() + ".png"
    }

    /**
     * Candidate asset file names for [emoji], most specific first.
     * Twemoji drops the U+FE0F variation selector from most file names
     * (☀️ is `2600.png`, not `2600-fe0f.png`), so both forms are tried.
     */
    fun emojiFileNames(emoji: String): List<String> {
        val full = emojiFileName(emoji)
        val withoutSelector = emojiFileName(
            emoji.filter { it.code != 0xFE0F }
        )
        return if (withoutSelector == full) {
            listOf(full)
        } else {
            listOf(full, withoutSelector)
        }
    }

    fun isSkinToneCapable(emoji: String): Boolean =
        stripSkinTones(emoji) in SKIN_TONE_BASES

    fun stripSkinTones(emoji: String): String {
        val builder = StringBuilder()
        var i = 0
        while (i < emoji.length) {
            val cp = Character.codePointAt(emoji, i)
            if (cp !in 0x1F3FB..0x1F3FF) builder.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return builder.toString()
    }

    /**
     * Apply skin tone [tone] (0 = lightest … 4 = darkest) to [emoji].
     * The modifier is inserted after the first person/body codepoint, which
     * also handles ZWJ sequences like 👩‍💻 -> 👩🏽‍💻.
     */
    fun withSkinTone(emoji: String, tone: Int): String {
        val base = stripSkinTones(emoji)
        val modifier = 0x1F3FB + tone.coerceIn(0, 4)
        val builder = StringBuilder()
        var i = 0
        var inserted = false
        while (i < base.length) {
            val cp = Character.codePointAt(base, i)
            builder.appendCodePoint(cp)
            if (!inserted && isPersonCodePoint(cp)) {
                builder.appendCodePoint(modifier)
                inserted = true
            }
            i += Character.charCount(cp)
        }
        if (!inserted) builder.appendCodePoint(modifier)
        return builder.toString()
    }

    private fun isPersonCodePoint(cp: Int): Boolean =
        cp == 0x261D || cp == 0x26F9 || cp in 0x270A..0x270D ||
            cp == 0x1F385 || cp in 0x1F44B..0x1F450 ||
            cp in 0x1F466..0x1F478 || cp == 0x1F47C ||
            cp in 0x1F930..0x1F939 || cp in 0x1F9D1..0x1F9DD ||
            cp in 0x1FAC3..0x1FAC5 || cp in 0x1FAF0..0x1FAF8

    /**
     * Length (in UTF-16 units) of the last grapheme-ish cluster in [text]:
     * flags, ZWJ sequences, skin tones, variation selectors and combining
     * marks are deleted as one unit. Input should be a bounded suffix
     * (the service passes at most the last 48 characters before the cursor).
     */
    fun lastGraphemeLength(text: String): Int {
        if (text.isEmpty()) return 0

        val codePoints = ArrayList<Int>()
        val starts = ArrayList<Int>()
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            codePoints.add(cp)
            starts.add(i)
            i += Character.charCount(cp)
        }

        var cluster = codePoints.size - 1
        // Join a trailing regional-indicator (flag) pair first.
        if (codePoints[cluster] in 0x1F1E6..0x1F1FF && cluster > 0 &&
            codePoints[cluster - 1] in 0x1F1E6..0x1F1FF
        ) {
            cluster--
            return text.length - starts[cluster]
        }

        while (cluster > 0) {
            val cp = codePoints[cluster]
            val previous = codePoints[cluster - 1]
            val isJoiner = cp == 0xFE0F || cp == 0x20E3 || cp == 0x200D ||
                cp in 0x1F3FB..0x1F3FF ||
                cp in 0x0300..0x036F || cp in 0xFE20..0xFE2F
            if (isJoiner || previous == 0x200D) {
                cluster--
            } else {
                break
            }
        }
        return text.length - starts[cluster]
    }
}
