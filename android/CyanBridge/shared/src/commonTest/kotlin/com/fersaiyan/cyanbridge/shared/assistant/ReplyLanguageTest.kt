package com.fersaiyan.cyanbridge.shared.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplyLanguageTest {
    @Test fun detectsClearReplies() {
        assertEquals("en", ReplyLanguage.detect("It is Friday and the weather is sunny in the city."))
        assertEquals("es", ReplyLanguage.detect("Hoy es viernes y el clima está muy soleado."))
        assertEquals("es", ReplyLanguage.detect("La reunión es mañana a las tres de la tarde."))
        assertEquals("fr", ReplyLanguage.detect("C'est une belle journée et il fait très beau dans la ville."))
        assertEquals("pt", ReplyLanguage.detect("Hoje é sexta-feira e o tempo está muito bom na cidade."))
        assertEquals("de", ReplyLanguage.detect("Heute ist Freitag und das Wetter ist sehr schön."))
    }

    @Test fun shortOrMixedRepliesAreNotJudged() {
        assertNull(ReplyLanguage.detect("12."))
        assertNull(ReplyLanguage.detect("Paris."))
        assertNull(ReplyLanguage.detect("Gracias means thank you."))
        assertFalse(ReplyLanguage.isOffTarget("Gracias means thank you.", "en"))
        assertFalse(ReplyLanguage.isOffTarget("It's Friday.", "en"))
    }

    @Test fun offTargetOnlyForSupportedAppLanguages() {
        val spanish = "Hoy es viernes y el clima está muy soleado."
        assertTrue(ReplyLanguage.isOffTarget(spanish, "en-US"))
        assertFalse(ReplyLanguage.isOffTarget(spanish, "es"))
        assertFalse(ReplyLanguage.isOffTarget(spanish, "zh-CN"))
        assertFalse(ReplyLanguage.isOffTarget(spanish, null))
        assertTrue(ReplyLanguage.supports("pt-BR"))
        assertFalse(ReplyLanguage.supports("ko"))
    }

    @Test fun notesNameTheAppLanguage() {
        assertTrue("again in English only" in ReplyLanguage.correctionNote("en-US"))
        assertTrue("Answer only in Portuguese" in ReplyLanguage.strictNote("pt-BR"))
    }
}
