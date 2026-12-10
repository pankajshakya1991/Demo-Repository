package com.jaadu.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BpeTokenizerTest {
    @Test
    fun tokenizesMultiWordWakePhraseIntoCompleteSentencePieceSequence() {
        val vocab = File.createTempFile("jaadu-bpe", ".vocab")
        try {
            vocab.writeText(
                listOf(
                    "▁HE\t-0.1",
                    "Y\t-0.2",
                    "▁JA\t-0.1",
                    "A\t-0.2",
                    "DU\t-0.2",
                    "▁J\t-0.5",
                    "ADU\t-0.5"
                ).joinToString("\n"),
                Charsets.UTF_8
            )
            val result = BpeTokenizer.tokenize("Hey Jaadu", vocab)
            assertEquals("▁HEY▁JAADU", result.split(" ").joinToString(""))
        } finally {
            vocab.delete()
        }
    }

    @Test
    fun writesBothWakePhraseVariantsWithTags() {
        val vocab = File.createTempFile("jaadu-bpe", ".vocab")
        val keywords = File.createTempFile("jaadu-kws", ".txt")
        try {
            vocab.writeText(
                listOf("▁HE\t-0.1", "Y\t-0.2", "▁JA\t-0.1", "A\t-0.2", "DU\t-0.2", "D\t-0.3", "U\t-0.3")
                    .joinToString("\n"),
                Charsets.UTF_8
            )
            BpeTokenizer.writeKeywordFile(listOf("HEY JAADU", "HEY JADU"), vocab, keywords)
            val lines = keywords.readLines().filter { it.isNotBlank() }
            assertEquals(2, lines.size)
            assertTrue(lines[0].endsWith("@hey_jaadu"))
            assertTrue(lines[1].endsWith("@hey_jadu"))
        } finally {
            vocab.delete()
            keywords.delete()
        }
    }
}
