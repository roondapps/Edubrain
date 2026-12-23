package com.edubrain.mobile.ai

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelIntegrityCheckerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun validGgufAndMatchingDigestPassIntegrityCheck() {
        val model = File(temporaryFolder.root, "model.gguf")
        model.writeBytes(byteArrayOf(0x47, 0x47, 0x55, 0x46, 1, 2, 3))
        File(temporaryFolder.root, "model.gguf.sha256")
            .writeText(ModelIntegrityChecker.sha256(model))

        assertTrue(ModelIntegrityChecker.hasGgufHeader(model))
        assertTrue(ModelIntegrityChecker.isIntact(model))
    }

    @Test
    fun changedModelAndNonGgufFileFailIntegrityCheck() {
        val model = File(temporaryFolder.root, "model.gguf")
        model.writeBytes(byteArrayOf(0x47, 0x47, 0x55, 0x46, 1, 2, 3))
        File(temporaryFolder.root, "model.gguf.sha256")
            .writeText(ModelIntegrityChecker.sha256(model))
        model.appendBytes(byteArrayOf(4))

        assertFalse(ModelIntegrityChecker.isIntact(model))

        model.writeBytes("not a model".toByteArray())
        assertFalse(ModelIntegrityChecker.hasGgufHeader(model))
    }
}
