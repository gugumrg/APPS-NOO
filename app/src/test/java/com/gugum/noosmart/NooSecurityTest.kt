package com.gugum.noosmart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NooSecurityTest {
    @Test
    fun sha256FingerprintIsFullLengthAndNormalized() {
        assertEquals(
            "7a51d064a1a216a692f753fcdab276e4ff201a01d8b66f56d50d4d719fd0dc87",
            nikDigest("1234-5678 9012 3456")
        )
        assertEquals(64, nikDigest("1234567890123456").length)
    }

    @Test
    fun legacyFingerprintRemainsCompatible() {
        assertEquals("7a51d064", legacyNikDigest("1234567890123456"))
    }

    @Test
    fun backupRestoreAcceptsOnlyLegacyOrFullSha256Hashes() {
        assertEquals("abcdef12", normalizeRestoredNikHash("ABCDEF12"))
        val fullHash = "a".repeat(64)
        assertEquals(fullHash, normalizeRestoredNikHash(fullHash))
        assertThrows(IllegalArgumentException::class.java) {
            normalizeRestoredNikHash("a".repeat(32))
        }
    }
}
