package com.edubrain.mobile.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectInputValidatorTest {
    @Test fun blankTitleRejected() = assertNotNull(ProjectInputValidator.validate("  ", "isi"))

    @Test fun blankDescriptionRejected() = assertNotNull(ProjectInputValidator.validate("Judul", ""))

    @Test fun validInputAccepted() = assertNull(ProjectInputValidator.validate("Judul", "Deskripsi"))

    @Test fun tooLongTitleRejected() {
        val long = "a".repeat(ProjectInputValidator.MAX_TITLE_LENGTH + 1)
        assertEquals("Judul maksimal 100 karakter.", ProjectInputValidator.validate(long, "isi"))
    }
}
