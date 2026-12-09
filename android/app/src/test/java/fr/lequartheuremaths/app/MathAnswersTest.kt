package fr.lequartheuremaths.app

import org.junit.Assert.*
import org.junit.Test

class MathAnswersTest {
    @Test fun fractionExacteEtSigne() {
        assertTrue(completionEqual("-5/6", "−5/6", true))
        assertTrue(completionEqual("5/-6", "−5/6", true))
        assertFalse(completionEqual("-10/12", "−5/6", true))
        assertFalse(completionEqual("-5/0", "−5/6", true))
        assertFalse(completionEqual("-5/7", "−5/6", true))
        assertNull(fractionParts("1000000001/1"))
    }
    @Test fun texteEtNombres() {
        assertTrue(completionEqual("2,5", "2.5"))
        assertTrue(completionEqual("Égalité", "egalite"))
        assertFalse(completionEqual("2,6", "2.5"))
        assertEquals("−5/6", fractionAnswer("f: −5/6"))
        assertNull(fractionAnswer("f: 1/0"))
        assertNull(fractionAnswer("f: x/2"))
    }
}
