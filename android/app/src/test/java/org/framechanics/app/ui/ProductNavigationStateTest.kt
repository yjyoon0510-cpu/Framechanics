package org.framechanics.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductNavigationStateTest {
    @Test
    fun `initial state presents camera without a selected historical result`() {
        val state = ProductNavigationState()
        assertEquals(ProductDestination.CAMERA, state.destination)
        assertEquals(ProductCaptureState.IDLE, state.captureState)
        assertNull(state.selectedHistorySessionId)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `navigation to results does not mutate ready capture state`() {
        val state = ProductNavigationState().previewReady().readyToAnalyze().navigate(ProductDestination.RESULTS)
        assertEquals(ProductDestination.RESULTS, state.destination)
        assertEquals(ProductCaptureState.READY_TO_ANALYZE, state.captureState)
        assertFalse(state.keepsPreviewVisible())
    }

    @Test
    fun `history navigation preserves recording and preview ownership`() {
        val state = ProductNavigationState().recordingStarted().navigate(ProductDestination.HISTORY)
        assertEquals(ProductDestination.HISTORY, state.destination)
        assertEquals(ProductCaptureState.RECORDING, state.captureState)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `selecting historical result does not change capture lifecycle`() {
        val state = ProductNavigationState().recordingStarted().selectHistory("session_a")
        assertEquals(ProductDestination.RESULTS, state.destination)
        assertEquals(ProductCaptureState.RECORDING, state.captureState)
        assertEquals("session_a", state.selectedHistorySessionId)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `return to camera preserves finalized analysis availability`() {
        val state = ProductNavigationState().previewReady().readyToAnalyze().navigate(ProductDestination.HISTORY).returnToCamera()
        assertEquals(ProductDestination.CAMERA, state.destination)
        assertEquals(ProductCaptureState.READY_TO_ANALYZE, state.captureState)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `finalizing keeps camera surface present across destination changes`() {
        val state = ProductNavigationState().finalizing().navigate(ProductDestination.RESULTS)
        assertEquals(ProductCaptureState.FINALIZING, state.captureState)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `analysis destination retains analysis lifecycle instead of resetting capture`() {
        val state = ProductNavigationState().readyToAnalyze().analyzing().navigate(ProductDestination.RESULTS)
        assertEquals(ProductDestination.RESULTS, state.destination)
        assertEquals(ProductCaptureState.ANALYZING, state.captureState)
        assertFalse(state.keepsPreviewVisible())
    }

    @Test
    fun `historical selection can be replaced without altering active capture`() {
        val state = ProductNavigationState().recordingStarted().selectHistory("old_a").selectHistory("old_b")
        assertEquals("old_b", state.selectedHistorySessionId)
        assertEquals(ProductCaptureState.RECORDING, state.captureState)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `beginning a new session clears only the selected historical result`() {
        val state = ProductNavigationState().previewReady().selectHistory("old_result").beginNewSession()
        assertEquals(ProductDestination.CAMERA, state.destination)
        assertEquals(ProductCaptureState.PREVIEW, state.captureState)
        assertNull(state.selectedHistorySessionId)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `camera return remains recoverable after an error state`() {
        val state = ProductNavigationState().failed().navigate(ProductDestination.HISTORY).returnToCamera()
        assertEquals(ProductDestination.CAMERA, state.destination)
        assertEquals(ProductCaptureState.ERROR, state.captureState)
        assertTrue(state.keepsPreviewVisible())
    }

    @Test
    fun `preview ready state remains ready after visiting history`() {
        val state = ProductNavigationState().previewReady().navigate(ProductDestination.HISTORY).returnToCamera()
        assertEquals(ProductCaptureState.PREVIEW, state.captureState)
        assertEquals(ProductDestination.CAMERA, state.destination)
        assertTrue(state.keepsPreviewVisible())
    }
}
