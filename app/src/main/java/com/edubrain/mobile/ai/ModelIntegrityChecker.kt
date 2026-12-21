package com.edubrain.mobile.ai

import java.io.File
import java.security.MessageDigest

object ModelIntegrityChecker {
    private val ggufMagic = byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte())

    fun hasGgufHeader(file: File): Boolean {
        if (!file.isFile || file.length() < ggufMagic.size) return false
        return file.inputStream().buffered().use { input ->
            ggufMagic.indices.all { input.read() == (ggufMagic[it].toInt() and 0xff) }
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isIntact(file: File): Boolean {
        if (!hasGgufHeader(file)) return false
        val checksum = File(file.parentFile, "${file.name}.sha256")
        if (!checksum.isFile) return false
        val expected = checksum.readText().trim().lowercase()
        return expected.matches(Regex("[0-9a-f]{64}")) && expected == sha256(file)
    }
}
