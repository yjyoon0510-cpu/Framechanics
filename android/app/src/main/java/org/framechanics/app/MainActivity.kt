package org.framechanics.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.Button
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import org.framechanics.app.capture.MultimodalSessionRecorder
import org.framechanics.app.capture.SessionRecorderListener
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.p6.P6ImportedMediaSessionImporter
import org.framechanics.app.p6.P6HistoryEntry
import org.framechanics.app.p6.P6ProductPresentation
import org.framechanics.app.p6.P6ProductSubmitController
import org.framechanics.app.p6.P6AnalysisStore
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.ui.ProductDestination
import org.framechanics.app.ui.ProductNavigationState
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class MainActivity : Activity(), SessionRecorderListener {
    private lateinit var recordButton: Button
    private lateinit var uploadButton: Button
    private lateinit var analyzeButton: Button
    private lateinit var cameraDestinationButton: Button
    private lateinit var resultsDestinationButton: Button
    private lateinit var historyDestinationButton: Button
    private lateinit var cameraContainer: View
    private lateinit var resultsContainer: View
    private lateinit var historyContainer: View
    private lateinit var historyList: LinearLayout
    private lateinit var recordingElapsed: Chronometer
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView
    private lateinit var recorder: MultimodalSessionRecorder
    /**
     * Owns the transition between accepting local background work and retiring
     * the activity executor.  A volatile destroyed flag alone cannot make the
     * check-and-submit sequence atomic with onDestroy.
     */
    private val analysisWorkerLock = Any()
    private val analysisWorker: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "framechanics-product-analysis")
    }
    private var previewReady = false
    private var pendingStart = false
    private var pendingAnalysis = false
    private var analysisRunning = false
    private var currentSessionDirectory: File? = null
    private var navigation = ProductNavigationState()
    private var displayedPresentation: P6ProductPresentation? = null
    private var historyEntries: List<P6HistoryEntry> = emptyList()
    // Protected by analysisWorkerLock. One trailing refresh is retained while
    // a read is active, so a newly persisted analysis cannot be hidden by an
    // older snapshot while rapid navigation still cannot create a backlog.
    private var historyRefreshQueued = false
    private var historyRefreshPending = false
    @Volatile private var destroyed = false
    private var systemBackCallback: OnBackInvokedCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val callback = OnBackInvokedCallback { handleBackNavigation() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
            systemBackCallback = callback
        }
        setContentView(R.layout.activity_main)
        recordButton = findViewById(R.id.record_button)
        uploadButton = findViewById(R.id.upload_button)
        analyzeButton = findViewById(R.id.analyze_button)
        cameraDestinationButton = findViewById(R.id.destination_camera)
        resultsDestinationButton = findViewById(R.id.destination_results)
        historyDestinationButton = findViewById(R.id.destination_history)
        cameraContainer = findViewById(R.id.camera_container)
        resultsContainer = findViewById(R.id.results_container)
        historyContainer = findViewById(R.id.history_container)
        historyList = findViewById(R.id.history_list)
        recordingElapsed = findViewById(R.id.recording_elapsed)
        statusText = findViewById(R.id.status_text)
        resultText = findViewById(R.id.result_text)
        val preview: TextureView = findViewById(R.id.camera_preview)
        recorder = MultimodalSessionRecorder(this, preview, this)
        restoreLatestPresentation()

        val recovered = recorder.recoverInterruptedSessions()
        if (recovered > 0) {
            statusText.text = "$recovered interrupted session(s) preserved and marked incomplete"
        }

        recordButton.setOnClickListener { handleRecordPressed() }
        uploadButton.setOnClickListener { openVideoPicker() }
        analyzeButton.setOnClickListener { handleAnalyzePressed() }
        cameraDestinationButton.setOnClickListener { showDestination(ProductDestination.CAMERA) }
        resultsDestinationButton.setOnClickListener { showDestination(ProductDestination.RESULTS) }
        historyDestinationButton.setOnClickListener { showDestination(ProductDestination.HISTORY) }
        findViewById<Button>(R.id.results_return_camera).setOnClickListener { showDestination(ProductDestination.CAMERA) }
        findViewById<Button>(R.id.history_return_camera).setOnClickListener { showDestination(ProductDestination.CAMERA) }
        renderDestination()

        if (hasPermission(Manifest.permission.CAMERA)) {
            recordButton.isEnabled = false
            statusText.text = "Opening camera preview"
            recorder.openPreview()
        } else {
            recordButton.isEnabled = true
            statusText.text = "Press Record to request camera and microphone permissions"
        }
    }

    private fun handleRecordPressed() {
        if (analysisRunning) {
            statusText.text = "Analysis is still running; wait before starting another session"
            return
        }
        if (recorder.isActive()) return
        pendingStart = true
        val needed = mutableListOf<String>()
        if (!hasPermission(Manifest.permission.CAMERA)) {
            if (wasRequested(Manifest.permission.CAMERA)) {
                pendingStart = false
                onError("Camera permission denied. Enable it in system settings to record video.")
                return
            }
            needed += Manifest.permission.CAMERA
        }
        if (!hasPermission(Manifest.permission.RECORD_AUDIO) && !wasRequested(Manifest.permission.RECORD_AUDIO)) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (needed.isNotEmpty()) {
            needed.forEach(::markRequested)
            requestPermissions(needed.toTypedArray(), REQUEST_CAPTURE_PERMISSIONS)
            statusText.text = "Waiting for capture permissions"
            return
        }
        startWhenPreviewReady()
    }

    private fun startWhenPreviewReady() {
        if (!hasPermission(Manifest.permission.CAMERA)) {
            pendingStart = false
            onError("Camera permission is required for a Gate 1 session")
            return
        }
        if (!previewReady) {
            recordButton.isEnabled = false
            statusText.text = "Opening camera preview"
            recorder.openPreview()
            return
        }
        pendingStart = false
        recordButton.isEnabled = false
        recorder.startSession(hasPermission(Manifest.permission.RECORD_AUDIO))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CAPTURE_PERMISSIONS) return
        if (!hasPermission(Manifest.permission.CAMERA)) {
            pendingStart = false
            recordButton.isEnabled = true
            onError("Camera permission denied; no session was started")
            return
        }
        startWhenPreviewReady()
    }

    override fun onPreviewReady() {
        previewReady = true
        if (!recorder.isActive()) navigation = navigation.previewReady()
        recordButton.isEnabled = !recorder.isActive()
        if (pendingStart) startWhenPreviewReady()
        renderDestination()
    }

    override fun onRecordingStarted(sessionId: String) {
        displayedPresentation = null
        navigation = navigation.beginNewSession().recordingStarted().returnToCamera()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        recordButton.isEnabled = false
        uploadButton.isEnabled = false
        analyzeButton.isEnabled = true
        analyzeButton.text = "Stop and Analyze"
        recordingElapsed.base = SystemClock.elapsedRealtime()
        recordingElapsed.visibility = View.VISIBLE
        recordingElapsed.start()
        statusText.text = "Recording $sessionId. Press Stop and Analyze to finalize this local recording."
        renderDestination()
    }

    override fun onSessionFinalized(sessionDirectory: File, manifest: SessionManifest) {
        navigation = navigation.readyToAnalyze()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        stopRecordingIndicator()
        recordButton.isEnabled = false
        uploadButton.isEnabled = true
        analyzeButton.isEnabled = false
        analyzeButton.text = getString(R.string.analyze)
        currentSessionDirectory = sessionDirectory
        if (pendingAnalysis) {
            pendingAnalysis = false
            startAnalysis(sessionDirectory, manifest.sessionId)
        } else {
            recordButton.isEnabled = previewReady
            analyzeButton.isEnabled = true
            statusText.text = "Finalized ${manifest.sessionId}; local artifacts and hashes verified. Press Analyze."
        }
        renderDestination()
    }

    override fun onSessionInterrupted(sessionDirectory: File?, message: String) {
        navigation = navigation.failed().returnToCamera()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        stopRecordingIndicator()
        pendingAnalysis = false
        recordButton.isEnabled = previewReady
        uploadButton.isEnabled = true
        analyzeButton.isEnabled = false
        statusText.text = "Session incomplete and preserved: $message"
        renderDestination()
    }

    override fun onStatus(message: String) {
        statusText.text = message
    }

    override fun onError(message: String) {
        navigation = navigation.failed()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (!recorder.isRecording()) stopRecordingIndicator()
        pendingAnalysis = false
        if (!recorder.isActive()) recordButton.isEnabled = previewReady || !hasPermission(Manifest.permission.CAMERA)
        uploadButton.isEnabled = !recorder.isActive()
        analyzeButton.isEnabled = recorder.isRecording() || currentSessionDirectory != null
        statusText.text = message
        renderDestination()
    }

    override fun onStop() {
        if (recorder.isActive()) {
            stopRecordingIndicator()
            recorder.interrupt("ACTIVITY_LEFT_FOREGROUND")
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            systemBackCallback?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
            systemBackCallback = null
        }
        synchronized(analysisWorkerLock) {
            destroyed = true
            analysisWorker.shutdown()
        }
        recorder.close()
        super.onDestroy()
    }

    private fun startAnalysis(sessionDirectory: File, sessionId: String) {
        if (analysisRunning) {
            statusText.text = "Analysis is already running for the current local session"
            return
        }
        analysisRunning = true
        navigation = navigation.analyzing().navigate(ProductDestination.RESULTS)
        statusText.text = "Analyzing $sessionId from preserved local evidence"
        resultText.text = "Analysis in progress"
        analyzeButton.isEnabled = false
        recordButton.isEnabled = false
        uploadButton.isEnabled = false
        renderDestination()
        val analysisWorkAccepted = enqueueAnalysisWork {
            val presentation = P6ProductSubmitController().submit(sessionDirectory)
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                analysisRunning = false
                navigation = navigation.readyToAnalyze().navigate(ProductDestination.RESULTS)
                displayedPresentation = presentation
                recordButton.isEnabled = previewReady
                uploadButton.isEnabled = true
                analyzeButton.isEnabled = currentSessionDirectory != null
                statusText.text = "Analysis finished for $sessionId"
                resultText.text = "${presentation.headline}. ${presentation.detail}"
                refreshHistory()
                renderDestination()
            }
        }
        if (!analysisWorkAccepted) {
            analysisRunning = false
            onError("Analysis cannot start because this activity is closing")
        }
    }

    private fun restoreLatestPresentation() {
        enqueueAnalysisWork {
            val sessionsRoot = AndroidSessionEnvironment.selectStorage(applicationContext).sessionsRoot
            val presentation = P6ProductSubmitController.restoreLatest(sessionsRoot)
            val entries = P6AnalysisStore().listHistory(sessionsRoot)
            runOnUiThread {
                if (!destroyed) {
                    if (presentation != null) {
                        displayedPresentation = presentation
                        resultText.text = "${presentation.headline}. ${presentation.detail}"
                    }
                    historyEntries = entries
                    renderHistory()
                    renderDestination()
                }
            }
        }
    }

    private fun showDestination(destination: ProductDestination) {
        navigation = navigation.navigate(destination)
        if (destination == ProductDestination.HISTORY) refreshHistory()
        renderDestination()
        if (destination == ProductDestination.CAMERA) reopenIdlePreviewForCamera()
    }

    /**
     * Returning from Results/History can recreate the TextureView surface.  Do
     * not accept Record until Camera2 confirms a preview bound to that surface.
     */
    private fun reopenIdlePreviewForCamera() {
        if (recorder.isActive() || analysisRunning || !hasPermission(Manifest.permission.CAMERA)) return
        previewReady = false
        recordButton.isEnabled = false
        statusText.text = "Opening camera preview"
        recorder.openPreview()
    }

    private fun renderDestination() {
        // Keep the TextureView attached while an in-progress Camera2 session owns it. Switching
        // product destinations is in-process navigation, never an implicit recording stop.
        cameraContainer.visibility = if (navigation.keepsPreviewVisible() || recorder.isActive()) View.VISIBLE else View.GONE
        resultsContainer.visibility = if (navigation.destination == ProductDestination.RESULTS) View.VISIBLE else View.GONE
        historyContainer.visibility = if (navigation.destination == ProductDestination.HISTORY) View.VISIBLE else View.GONE
        cameraDestinationButton.isEnabled = navigation.destination != ProductDestination.CAMERA
        resultsDestinationButton.isEnabled = navigation.destination != ProductDestination.RESULTS
        historyDestinationButton.isEnabled = navigation.destination != ProductDestination.HISTORY
        if (navigation.destination == ProductDestination.RESULTS) {
            resultText.text = P6ProductPresentation.resultsScreenText(displayedPresentation, analysisRunning)
        }
        if (recorder.isActive()) {
            statusText.text = when (navigation.destination) {
                ProductDestination.CAMERA -> "Recording remains active. Press Stop and Analyze to finalize this local recording."
                ProductDestination.RESULTS -> "Recording remains active. Results are visible below; tap Camera to return to the live preview."
                ProductDestination.HISTORY -> "Recording remains active. History is visible below; tap Camera to return to the live preview."
            }
        }
    }

    private fun refreshHistory() {
        val reserved = synchronized(analysisWorkerLock) {
            if (destroyed || analysisWorker.isShutdown) {
                false
            } else if (historyRefreshQueued) {
                historyRefreshPending = true
                false
            } else {
                historyRefreshQueued = true
                true
            }
        }
        if (!reserved) return
        val accepted = enqueueAnalysisWork {
            val entries = P6AnalysisStore().listHistory(
                AndroidSessionEnvironment.selectStorage(applicationContext).sessionsRoot,
            )
            runOnUiThread {
                val refreshAgain = synchronized(analysisWorkerLock) {
                    historyRefreshQueued = false
                    historyRefreshPending.also { historyRefreshPending = false }
                }
                if (destroyed) return@runOnUiThread
                historyEntries = entries
                renderHistory()
                renderDestination()
                if (refreshAgain) refreshHistory()
            }
        }
        if (!accepted) synchronized(analysisWorkerLock) {
            historyRefreshQueued = false
            historyRefreshPending = false
        }
    }

    /**
     * A destroy-time restore callback must not submit a second task to an
     * executor that onDestroy has retired.  Ignoring that callback is safe:
     * the next activity instance restores directly from local evidence.
     */
    private fun enqueueAnalysisWork(work: () -> Unit): Boolean {
        synchronized(analysisWorkerLock) {
            if (destroyed || analysisWorker.isShutdown) return false
            return try {
                analysisWorker.execute(work)
                true
            } catch (_: RejectedExecutionException) {
                // ExecutorService can reject only after retirement in this
                // activity. A future instance restores from the same
                // immutable local session store, so a stale refresh is safe
                // to drop rather than resubmit.
                false
            }
        }
    }

    private fun renderHistory() {
        historyList.removeAllViews()
        if (historyEntries.isEmpty()) {
            historyList.addView(TextView(this).apply { text = "No integrity-verified local analyses yet." })
            return
        }
        historyEntries.forEach { entry ->
            historyList.addView(Button(this).apply {
                val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.persistedAtEpochMillis))
                text = "$date — ${entry.presentation.headline}"
                setOnClickListener {
                    displayedPresentation = entry.presentation
                    navigation = navigation.selectHistory(entry.sessionId)
                    renderDestination()
                }
            })
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    private fun handleBackNavigation() {
        if (navigation.destination != ProductDestination.CAMERA) {
            showDestination(ProductDestination.CAMERA)
        } else {
            finish()
        }
    }

    private fun handleAnalyzePressed() {
        if (analysisRunning) {
            statusText.text = "Analysis is already running for the current local session"
            return
        }
        if (recorder.isRecording()) {
            pendingAnalysis = true
            analyzeButton.isEnabled = false
            analyzeButton.text = "Finalizing"
            navigation = navigation.finalizing().returnToCamera()
            statusText.text = "Finalizing the local recording before analysis"
            renderDestination()
            recorder.submit()
            return
        }
        val session = currentSessionDirectory
        if (session == null) {
            onError("Record or upload a video before analysis")
            return
        }
        startAnalysis(session, session.name)
    }

    private fun openVideoPicker() {
        if (analysisRunning) {
            statusText.text = "Analysis is still running; wait before selecting another video"
            return
        }
        if (recorder.isActive()) {
            onError("Finish the active recording before selecting another video")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("video/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(intent, REQUEST_OPEN_VIDEO)
    }

    @Deprecated("System picker callback is used to avoid an additional UI framework dependency")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_OPEN_VIDEO || resultCode != RESULT_OK) return
        val uri = data?.data ?: run {
            onError("No video was selected")
            return
        }
        if (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        importVideo(uri)
    }

    private fun importVideo(uri: Uri) {
        displayedPresentation = null
        navigation = navigation.beginNewSession()
        statusText.text = "Copying selected video into a local immutable session"
        recordButton.isEnabled = false
        uploadButton.isEnabled = false
        analyzeButton.isEnabled = false
        val importWorkAccepted = enqueueAnalysisWork {
            val imported = runCatching { P6ImportedMediaSessionImporter(applicationContext).import(uri) }
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                recordButton.isEnabled = previewReady || !hasPermission(Manifest.permission.CAMERA)
                uploadButton.isEnabled = true
                imported.onSuccess { session ->
                    currentSessionDirectory = session.files.sessionDirectory
                    analyzeButton.isEnabled = true
                    statusText.text = "Imported ${session.manifest.sessionId}; local copy and hash finalized. Press Analyze."
                }.onFailure { error ->
                    statusText.text = "Import refused safely: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }
        if (!importWorkAccepted) {
            onError("Import cannot start because this activity is closing")
        }
    }

    private fun hasPermission(permission: String): Boolean =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun wasRequested(permission: String): Boolean =
        getPreferences(MODE_PRIVATE).getBoolean("requested:$permission", false)

    private fun markRequested(permission: String) {
        getPreferences(MODE_PRIVATE).edit().putBoolean("requested:$permission", true).apply()
    }

    private fun stopRecordingIndicator() {
        recordingElapsed.stop()
        recordingElapsed.visibility = View.GONE
    }

    companion object {
        private const val REQUEST_CAPTURE_PERMISSIONS = 100
        private const val REQUEST_OPEN_VIDEO = 101
    }
}
