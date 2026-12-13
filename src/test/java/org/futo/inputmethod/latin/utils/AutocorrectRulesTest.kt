package org.futo.inputmethod.latin.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutocorrectRulesTest {
    @Test fun `texting letters are not capitalised`() {
        assertTrue(AutocorrectRules.isUnwantedCaseChange("u", "U"))
        assertTrue(AutocorrectRules.isUnwantedCaseChange("r", "R"))
        assertTrue(AutocorrectRules.isUnwantedCaseChange("n", "N"))
    }

    @Test fun `i is still capitalised`() {
        assertFalse(AutocorrectRules.isUnwantedCaseChange("i", "I"))
    }

    @Test fun `other corrections are left alone`() {
        assertFalse(AutocorrectRules.isUnwantedCaseChange("u", "you"))     // not only case
        assertFalse(AutocorrectRules.isUnwantedCaseChange("U", "u"))       // typed a capital
        assertFalse(AutocorrectRules.isUnwantedCaseChange("monday", "Monday"))
        assertFalse(AutocorrectRules.isUnwantedCaseChange("u", "u"))
        assertFalse(AutocorrectRules.isUnwantedCaseChange("1", "1"))
        assertFalse(AutocorrectRules.isUnwantedCaseChange(null, "U"))
        assertFalse(AutocorrectRules.isUnwantedCaseChange("", "U"))
    }
}
