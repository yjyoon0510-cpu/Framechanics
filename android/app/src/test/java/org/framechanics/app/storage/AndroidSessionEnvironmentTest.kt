package org.framechanics.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AndroidSessionEnvironmentTest {
    @Test
    fun `mounted external storage with sufficient space is selected`() {
        val selection = selectStorageCandidate(
            externalRoot = File("external"),
            externalMounted = true,
            externalUsableBytes = 256L * 1024L * 1024L,
            internalFilesRoot = File("internal"),
        )

        assertEquals("APP_SPECIFIC_EXTERNAL_PERSISTENT", selection.description)
        assertEquals(File("external", "sessions"), selection.sessionsRoot)
        assertTrue(selection.warnings.isEmpty())
    }

    @Test
    fun `missing external storage selects internal fallback with explicit warning`() {
        val selection = selectStorageCandidate(
            externalRoot = null,
            externalMounted = false,
            externalUsableBytes = 0,
            internalFilesRoot = File("internal"),
        )

        assertEquals("APP_SPECIFIC_INTERNAL_PERSISTENT_FALLBACK", selection.description)
        assertEquals(File("internal", "sessions"), selection.sessionsRoot)
        assertEquals(listOf("APP_SPECIFIC_EXTERNAL_UNAVAILABLE"), selection.warnings)
    }

    @Test
    fun `unmounted or low-space external storage selects internal fallback`() {
        val lowSpace = selectStorageCandidate(
            externalRoot = File("external"),
            externalMounted = true,
            externalUsableBytes = 256L * 1024L * 1024L - 1,
            internalFilesRoot = File("internal"),
        )
        val unmounted = selectStorageCandidate(
            externalRoot = File("external"),
            externalMounted = false,
            externalUsableBytes = Long.MAX_VALUE,
            internalFilesRoot = File("internal"),
        )

        assertEquals("APP_SPECIFIC_INTERNAL_PERSISTENT_FALLBACK", lowSpace.description)
        assertEquals("APP_SPECIFIC_INTERNAL_PERSISTENT_FALLBACK", unmounted.description)
        assertEquals(
            listOf("APP_SPECIFIC_EXTERNAL_NOT_WRITABLE_OR_LOW_SPACE"),
            lowSpace.warnings,
        )
        assertEquals(lowSpace.warnings, unmounted.warnings)
    }
}
