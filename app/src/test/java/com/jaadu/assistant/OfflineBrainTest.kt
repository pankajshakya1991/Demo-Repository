package com.jaadu.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineBrainTest {
    @Test fun answersCommonGeneralKnowledgeWithoutModel() {
        assertEquals("नई दिल्ली भारत की राजधानी है।", OfflineBrain.answer("What is the capital of India?"))
        assertEquals("पानी का रासायनिक सूत्र H₂O है।", OfflineBrain.answer("पानी का रासायनिक सूत्र क्या है?"))
    }

    @Test fun calculatesSimpleEnglishAndHindiArithmetic() {
        assertEquals("जवाब है 12।", OfflineBrain.answer("5 plus 7"))
        assertEquals("जवाब है 8।", OfflineBrain.answer("10 में से 2 घटाओ")) // unsupported sentence form should not fabricate
    }

    @Test fun unknownQuestionsDoNotPretendToKnow() {
        assertTrue(OfflineBrain.answer("Explain a topic not in the offline knowledge pack").isEmpty())
    }
}
