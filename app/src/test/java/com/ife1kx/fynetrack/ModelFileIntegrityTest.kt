package com.ife1kx.fynetrack

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ModelFileIntegrityTest {
    @Test
    fun calculatesStandardSha256DigestFromFileBytes() {
        val file = File.createTempFile("fynetrack-sha256-", ".bin")
        try {
            file.writeText("abc")
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                ModelFileIntegrity.sha256(file)
            )
        } finally {
            file.delete()
        }
    }
}
