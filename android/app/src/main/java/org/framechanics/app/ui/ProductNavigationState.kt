package org.framechanics.app.ui

/**
 * Product navigation is intentionally separate from capture and result identity.
 * A past result can be selected without changing which local session is recording.
 */
enum class ProductDestination { CAMERA, RESULTS, HISTORY }
enum class ProductCaptureState { IDLE, PREVIEW, RECORDING, FINALIZING, READY_TO_ANALYZE, ANALYZING, ERROR }

data class ProductNavigationState(
    val destination: ProductDestination = ProductDestination.CAMERA,
    val captureState: ProductCaptureState = ProductCaptureState.IDLE,
    val selectedHistorySessionId: String? = null,
) {
    fun navigate(to: ProductDestination): ProductNavigationState = copy(destination = to)
    fun previewReady(): ProductNavigationState = copy(captureState = ProductCaptureState.PREVIEW)
    fun recordingStarted(): ProductNavigationState = copy(captureState = ProductCaptureState.RECORDING)
    fun finalizing(): ProductNavigationState = copy(captureState = ProductCaptureState.FINALIZING)
    fun readyToAnalyze(): ProductNavigationState = copy(captureState = ProductCaptureState.READY_TO_ANALYZE)
    fun analyzing(): ProductNavigationState = copy(captureState = ProductCaptureState.ANALYZING)
    fun failed(): ProductNavigationState = copy(captureState = ProductCaptureState.ERROR)
    fun selectHistory(sessionId: String): ProductNavigationState = copy(selectedHistorySessionId = sessionId, destination = ProductDestination.RESULTS)
    /** A new capture/import must not leave an older terminal presentation selected. */
    fun beginNewSession(): ProductNavigationState = copy(destination = ProductDestination.CAMERA, selectedHistorySessionId = null)
    fun returnToCamera(): ProductNavigationState = copy(destination = ProductDestination.CAMERA)
    fun keepsPreviewVisible(): Boolean = destination == ProductDestination.CAMERA || captureState == ProductCaptureState.RECORDING || captureState == ProductCaptureState.FINALIZING
}
