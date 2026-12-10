package com.jaadu.assistant

import java.io.File
import java.util.Locale

/** SentencePiece unigram/Viterbi tokenizer for sherpa-onnx KWS keyword files. */
object BpeTokenizer {
    private data class Piece(val text: String, val score: Double)

    fun writeKeywordFile(phrases: List<String>, vocabularyFile: File, outputFile: File) {
        require(phrases.isNotEmpty()) { "At least one wake phrase is required." }
        val lines = phrases.mapIndexed { index, phrase ->
            val tag = if (index == 0) "hey_jaadu" else "hey_jadu"
            tokenize(phrase, vocabularyFile) + " :1.5 #0.25 @" + tag
        }
        outputFile.writeText(lines.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
    }

    fun tokenize(phrase: String, vocabularyFile: File): String {
        require(vocabularyFile.isFile) { "BPE vocabulary file is missing." }
        val pieces = vocabularyFile.readLines(Charsets.UTF_8).mapNotNull { line ->
            val split = line.lastIndexOf('\t')
            if (split <= 0) null
            else {
                val token = line.substring(0, split)
                val score = line.substring(split + 1).trim().toDoubleOrNull()
                if (token.isBlank() || score == null) null else Piece(token, score)
            }
        }
        require(pieces.isNotEmpty()) { "BPE vocabulary is empty or invalid." }

        val normalized = "▁" + phrase.trim()
            .uppercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .replace(" ", "▁")
        val best = DoubleArray(normalized.length + 1) { Double.NEGATIVE_INFINITY }
        val previous = arrayOfNulls<Pair<Int, String>>(normalized.length + 1)
        best[0] = 0.0

        for (position in normalized.indices) {
            val currentScore = best[position]
            if (currentScore == Double.NEGATIVE_INFINITY) continue
            for (piece in pieces) {
                if (!normalized.startsWith(piece.text, position)) continue
                val next = position + piece.text.length
                val candidate = currentScore + piece.score
                if (candidate > best[next]) {
                    best[next] = candidate
                    previous[next] = position to piece.text
                }
            }
        }

        require(best[normalized.length] != Double.NEGATIVE_INFINITY) {
            "The wake phrase could not be tokenized by the downloaded English vocabulary."
        }
        val result = ArrayList<String>()
        var cursor = normalized.length
        while (cursor > 0) {
            val step = previous[cursor] ?: throw IllegalStateException("Could not reconstruct BPE tokens.")
            result.add(step.second)
            cursor = step.first
        }
        result.reverse()
        return result.joinToString(" ")
    }
}
