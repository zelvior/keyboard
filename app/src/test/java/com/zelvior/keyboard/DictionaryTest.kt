package com.zelvior.keyboard

import com.zelvior.keyboard.data.EmojiData
import com.zelvior.keyboard.engine.Dictionary
import com.zelvior.keyboard.engine.LanguageData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryTest {

    private val dictionary = Dictionary(
        listOf("the", "then", "them", "there", "hello", "help", "world", "word")
    )

    @Test
    fun prefixSuggestionsAreFrequentFirst() {
        val result = dictionary.suggestions("th")
        assertEquals("the", result.first())
        assertTrue(result.containsAll(listOf("then", "them", "there")))
    }

    @Test
    fun autocorrectFixesTransposition() {
        assertEquals("the", dictionary.autocorrect("teh"))
    }

    @Test
    fun autocorrectLeavesCorrectWordsAlone() {
        assertNull(dictionary.autocorrect("hello"))
        assertNull(dictionary.autocorrect("hi"))
    }

    @Test
    fun swipeDecodeCollapsesRepeats() {
        // Finger crosses h-e-l-o (double l collapsed by the trail).
        // The collapsed trail "helo" is one edit from both "hello" and
        // "help"; without touch geometry either is a plausible decode.
        val decoded = dictionary.swipeDecode("helo")
        assertTrue(decoded == "hello" || decoded == "help")
        assertEquals("helo", Dictionary.collapseRepeats("helllooo"))
    }

    @Test
    fun languagePacksHaveRows() {
        for (pack in LanguageData.packs) {
            assertTrue(pack.id, pack.letterRows.isNotEmpty())
            assertTrue(pack.id, pack.letterRows.all { it.isNotEmpty() })
        }
        assertEquals("en", LanguageData.byId("does-not-exist").id)
        assertEquals("ur", LanguageData.byId("ur").id)
    }

    @Test
    fun emojiFileNamesAreTwemojiStyle() {
        assertEquals("1f600.png", EmojiData.emojiFileName("😀"))
        assertEquals(
            "1f44d-1f3fd.png",
            EmojiData.emojiFileName("👍🏽")
        )
        assertEquals(
            "1f1f5-1f1f0.png",
            EmojiData.emojiFileName("🇵🇰")
        )
    }

    @Test
    fun skinToneModifiersAreInsertedAfterBase() {
        assertEquals("👍🏽", EmojiData.withSkinTone("👍", 2))
        assertEquals("👩🏽‍💻", EmojiData.withSkinTone("👩‍💻", 2))
        // Re-toning replaces the existing modifier.
        assertEquals("👍🏿", EmojiData.withSkinTone("👍🏽", 4))
    }

    @Test
    fun graphemeDeletionKeepsSequencesTogether() {
        assertEquals(1, EmojiData.lastGraphemeLength("hello "))
        // Skin-tone emoji: base + modifier = 4 UTF-16 units.
        assertEquals(4, EmojiData.lastGraphemeLength("ok👍🏽"))
        // Flag: two regional indicators = 4 UTF-16 units.
        assertEquals(4, EmojiData.lastGraphemeLength("ok🇵🇰"))
        // ZWJ family deletes as one cluster.
        val family = "ok👨‍👩‍👧"
        assertEquals(family.length - 2, EmojiData.lastGraphemeLength(family))
    }
}
