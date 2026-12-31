package com.zelvior.keyboard.engine

/** One-handed / floating placement of the whole keyboard. */
enum class HandMode { OFF, LEFT, RIGHT, FLOAT }

/** What a single key does. */
enum class KeyKind {
    LETTER,
    SHIFT,
    DELETE,
    SPACE,
    ENTER,
    MODE_NUMBERS,   // "123"
    MODE_LETTERS,   // "ABC"
    MODE_SYMBOLS_2, // "#+="
    EMOJI_KEY,
    SETTINGS_KEY
}

/**
 * One key in a layout. [weight] is in abstract units where a full row is
 * 320 units, mirroring how a phone keyboard proportions its keys.
 */
data class KeyDef(
    val id: String,
    val label: String,
    val kind: KeyKind = KeyKind.LETTER,
    val weight: Float = 32f
)

/**
 * A language is just data: letter rows (no spaces), a space-bar label,
 * whether the physical layout reads right-to-left, and an optional
 * plain-text dictionary asset (one word per line, most frequent first).
 *
 * Adding a language means adding one pack here plus optionally a
 * dictionary file under assets/dict/. The core keyboard never changes.
 */
data class LanguagePack(
    val id: String,
    val displayName: String,
    val nativeName: String,
    val localeTag: String,
    val letterRows: List<String>,
    val spaceLabel: String,
    val rtlLayout: Boolean = false,
    val dictionaryAsset: String? = null,
    val englishLike: Boolean = true
)

object LanguageData {

    val ENGLISH = LanguagePack(
        id = "en",
        displayName = "English",
        nativeName = "English (US)",
        localeTag = "en_US",
        letterRows = listOf(
            "qwertyuiop",
            "asdfghjkl",
            "zxcvbnm"
        ),
        spaceLabel = "space",
        dictionaryAsset = "dict/en.txt"
    )

    val URDU = LanguagePack(
        id = "ur",
        displayName = "Urdu",
        nativeName = "اردو",
        localeTag = "ur_PK",
        letterRows = listOf(
            "قوعرخیطاںے",
            "سشدژزچگہجح",
            "ظٹڈڑکلبنم"
        ),
        spaceLabel = "",
        rtlLayout = true,
        dictionaryAsset = "dict/ur.txt",
        englishLike = false
    )

    val FRENCH = LanguagePack(
        id = "fr",
        displayName = "French",
        nativeName = "Français",
        localeTag = "fr_FR",
        letterRows = listOf(
            "azertyuiop",
            "qsdfghjklm",
            "wxcvbn"
        ),
        spaceLabel = "espace"
    )

    val GERMAN = LanguagePack(
        id = "de",
        displayName = "German",
        nativeName = "Deutsch",
        localeTag = "de_DE",
        letterRows = listOf(
            "qwertzuiop",
            "asdfghjk",
            "yxcvbnm"
        ),
        spaceLabel = ""
    )

    val SPANISH = LanguagePack(
        id = "es",
        displayName = "Spanish",
        nativeName = "Español",
        localeTag = "es_ES",
        letterRows = listOf(
            "qwertyuiop",
            "asdfghjklñ",
            "zxcvbnm"
        ),
        spaceLabel = "espacio"
    )

    val packs: List<LanguagePack> = listOf(ENGLISH, URDU, FRENCH, GERMAN, SPANISH)

    fun byId(id: String): LanguagePack =
        packs.firstOrNull { it.id == id } ?: ENGLISH

    // ---- Symbol pages (shared by all Latin-style packs) -------------------

    val digitRow = "1234567890"
    val symbolRowA = "-/:;()$&@\""
    val symbolRowB1 = "[]{}#%^*+="
    val symbolRowB2 = "_\\|~<>€£¥•"
    /** Punctuation offered on the third symbol row, after the mode key. */
    val symbolRowC = ".,?!'"

    // ---- Long-press alternatives ------------------------------------------
    // Maps a base character to the extra characters shown when it is
    // long-pressed and the finger slides. The base character itself is
    // prepended by the keyboard, so it is not repeated here.

    val accents: Map<Char, String> = mapOf(
        'a' to "àáâãäåāăæ",
        'e' to "èéêëēĕę",
        'i' to "ìíîïīĭįı",
        'o' to "òóôõöøōŏœ",
        'u' to "ùúûüūŭůűų",
        'y' to "ýÿŷ",
        'n' to "ñńņ",
        'c' to "çćĉċč",
        's' to "ßśŝşš",
        'l' to "ł",
        'z' to "źżž",
        'g' to "ĝğġģ",
        'h' to "ĥħ",
        'j' to "ĵ",
        't' to "ţťŧ",
        'd' to "ďđð",
        'r' to "ŕř",
        'w' to "ŵ",
        '.' to ",?!:;…",
        ',' to ".?!…",
        '!' to "¡",
        '?' to "¿",
        '-' to "–—",
        '\'' to "‘’`´^",
        ' ' to ".,?!:;…",
        // Number keys: long-press shows the small symbol versions.
        '1' to "!@#$%^&*(",
        '2' to "~!@#$%^&*(",
        '3' to "#$%^&*()!@",
        '4' to "$%^&*()!@#",
        '5' to "%^&*()!@#$",
        '6' to "^&*()!@#$%",
        '7' to "&*()!@#$%^",
        '8' to "*()!@#$%^&",
        '9' to "()!@#$%^&*",
        '0' to "~`!@#$%^&*"
    )

    fun alternativesFor(ch: Char): List<Char> {
        val extra = accents[ch.lowercaseChar()] ?: return emptyList()
        val upper = ch.isUpperCase()
        return extra.map { if (upper) it.uppercaseChar() else it }
    }
}
