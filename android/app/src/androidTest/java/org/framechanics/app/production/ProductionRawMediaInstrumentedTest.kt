package org.framechanics.app.production

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.*
import org.framechanics.app.result.*
import org.framechanics.app.storage.IntegrityVerifier
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

/** Android-only raw-media smoke gate. Its descriptor remains outside production inference. */
@RunWith(AndroidJUnit4::class)
class ProductionRawMediaInstrumentedTest {
    @Test fun generatedAvcFixtureIsValidAndroidMedia() {
        val fixture = fixture("media")
        assertTrue(fixture.pts.isNotEmpty()); assertEquals(fixture.pts, readPts(fixture.video))
    }

    @Test fun validFinalizedGeneratedSessionRunsProductionSubmit() {
        val fixture = fixture("submit"); val result = submit(fixture.session)
        if (!result.trace.records.any { it.stage == ScientificStageId.GATE2_INDEXING_TIMING && it.status == ScientificStageStatus.COMPLETE }) {
            throw AssertionError("normal_trace=${result.trace}; diagnostic=${caughtPipelineDiagnostic(fixture.session)}")
        }
    }

    @Test fun productionGate2PreservesActualMp4Pts() {
        val fixture = fixture("pts"); submit(fixture.session)
        val index = File(fixture.session.parentFile, "derived_scientific/gate2/${fixture.session.name}").walkTopDown()
            .firstOrNull { it.name == "observation_index.json" } ?: throw AssertionError("missing production Gate 2 index")
        val expected = readPts(fixture.video)
        val actual = org.framechanics.app.gate2.contract.ObservationIndexJsonCodec.decode(index.readText()).video!!.let { track ->
            listOfNotNull(track.firstPresentationTimeUs, track.lastPresentationTimeUs) }
        assertEquals(expected.first(), actual.first()); assertEquals(expected.last(), actual.last())
    }

    @Test fun corruptedGeneratedSessionFailsClosed() {
        val fixture = fixture("corrupt")
        val declaredHash = ManifestJsonCodec.decode(File(fixture.session, "manifest.json").readText())
            .artifacts.single { it.artifactId == "video" }.sha256
        fixture.video.appendBytes(byteArrayOf(0x7f))
        val config = ScientificPipelineConfiguration(gateAlgorithmVersions=(1..8).associate { "gate$it" to "raw-media-smoke" })
        val admission = SubmitScientificExecutionAdmission.admit(fixture.session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config)
        assertTrue("admission=$admission", admission is SubmitScientificAdmission.Rejected)
        assertEquals(ScientificFailureCategory.CORRUPT_EVIDENCE, (admission as SubmitScientificAdmission.Rejected).category)
        assertEquals(declaredHash, ManifestJsonCodec.decode(File(fixture.session, "manifest.json").readText()).artifacts.single { it.artifactId == "video" }.sha256)
        assertNotEquals(declaredHash, IntegrityVerifier.sha256(fixture.video))
        assertFalse(File(fixture.session.parentFile, "derived_scientific/gate2/${fixture.session.name}").exists())
    }

    @Test fun submitSurfaceDoesNotAcceptObservationIndexOrDecodedSamples() {
        val forbidden = setOf("ObservationIndex", "ContainerSample", "DecodedFrameObservation")
        assertTrue(SubmitScientificExecutionRequest::class.java.declaredFields.none { it.type.simpleName in forbidden })
        assertTrue(SubmitSafeScientificExecutor::class.java.methods.none { m -> m.parameterTypes.any { it.simpleName in forbidden } })
    }

    @Test fun generatedSessionTerminatesAtValidCurrentCameraWorldBoundary() {
        val fixture = fixture("boundary"); val result = submit(fixture.session)
        if (!result.trace.records.any { it.stage == ScientificStageId.CAMERA_HYPOTHESES && it.status in setOf(ScientificStageStatus.NOT_IDENTIFIABLE, ScientificStageStatus.INSUFFICIENT_DATA) }) {
            throw AssertionError("normal_trace=${result.trace}; diagnostic=${caughtPipelineDiagnostic(fixture.session)}")
        }
        assertTrue(result.trace.records.any { it.stage == ScientificStageId.WORLD_STATE_GATE3 })
    }

    @Test fun rawSubmitReachesTypedGate4TerminalStateWithoutFabricatingAnEvent() {
        val fixture = fixture("gate4_terminal"); val result = submit(fixture.session)
        val gate4 = result.trace.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }
        assertTrue("gate4=$gate4", gate4.status in setOf(ScientificStageStatus.COMPLETE, ScientificStageStatus.NOT_IDENTIFIABLE,
            ScientificStageStatus.INSUFFICIENT_DATA, ScientificStageStatus.MODEL_INADEQUATE))
        assertFalse("gate4=$gate4", gate4.status == ScientificStageStatus.NOT_STARTED)
        if (gate4.status == ScientificStageStatus.INSUFFICIENT_DATA) {
            assertTrue(gate4.diagnostics.contains("EVENT_INFERENCE_NOT_ADMITTED_WITHOUT_RETAINED_WORLD_ALTERNATIVE"))
            assertTrue(gate4.resultNodeIds.isEmpty())
        }
    }

    @Test fun rv04InsufficientWorldReachesTypedGate4RefusalWithoutEventOrMechanics() {
        val fixture = fixture("rv04_insufficient_world"); val result = submit(fixture.session)
        val gate4 = result.trace.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }
        assertEquals(ScientificStageStatus.INSUFFICIENT_DATA, gate4.status)
        assertEquals(ScientificFailureCategory.INSUFFICIENT_DATA, gate4.failureCategory)
        assertTrue(gate4.diagnostics.contains("WORLD_STATE_INSUFFICIENT_DATA"))
        assertTrue(gate4.diagnostics.contains("EVENT_INFERENCE_NOT_ADMITTED_WITHOUT_RETAINED_WORLD_ALTERNATIVE"))
        assertTrue(gate4.resultNodeIds.isEmpty())
        assertEquals(0, gate4.resources.eventHypothesisCount)
        val gate5 = result.trace.records.single { it.stage == ScientificStageId.GATE5_MECHANICS }
        assertEquals(ScientificStageStatus.REFUSED, gate5.status)
        assertTrue(gate5.diagnostics.contains("NO_EVENT_GRAPH_ADMITTED_FROM_INSUFFICIENT_WORLD_STATE"))
    }

    private data class Fixture(val session: File, val video: File, val pts: List<Long>)
    private fun fixture(label: String): Fixture {
        val root = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
        val session = File(root, "raw_media_smoke/${label}_${UUID.randomUUID()}").also { it.mkdirs() }
        val video = File(session, "raw/video_primary.mp4").also { it.parentFile!!.mkdirs() }
        val pts = encode(video)
        val camera = File(session, "metadata/camera_capture.jsonl").also { it.parentFile!!.mkdirs(); it.writeText(pts.indices.flatMap { i -> listOf(
            "{\"record_type\":\"CAPTURE_STARTED\",\"frame_number\":$i,\"exposure_start_timestamp_nanos\":${pts[i] * 1000},\"clock_domain_id\":\"camera_clock\"}",
            "{\"record_type\":\"TOTAL_CAPTURE_RESULT\",\"frame_number\":$i,\"sequence_id\":1,\"sensor_timestamp_nanos\":${pts[i] * 1000},\"clock_domain_id\":\"camera_clock\"}"
        ) }.joinToString("\n")) }
        fun artifact(id: String, type: String, file: File) = ArtifactRecord(artifactId=id, type=type, relativePath=file.relativeTo(session).path.replace('\\','/'), mediaType="application/octet-stream", format="androidTest", byteLength=file.length(), sha256=IntegrityVerifier.sha256(file), state=ArtifactState.FINALIZED, immutable=true, createdBy="androidTest")
        val manifest = SessionManifest(sessionId=session.name, lifecycleState=SessionLifecycleState.FINALIZED, createdWallTimeEpochMillis=1, sessionTimeOrigin="fixture_native", storageLocation="androidTest", deviceProvenance=DeviceProvenance("androidTest",1,"fixture","generic","avd","avd","avd","1",36),
            clockDomains=listOf(ClockDomainRecord("video_clock","mp4","MICROSECOND","pts"),ClockDomainRecord("camera_clock","camera","NANOSECOND","sensor")),
            clockRelations=listOf(ClockRelationRecord("video_clock","camera_clock",ClockRelationState.CLOCK_RELATION_UNKNOWN)), artifacts=listOf(artifact("video","ENCODED_VIDEO",video),artifact("camera","CAMERA_CAPTURE_METADATA",camera)),
            video=VideoStreamRecord(availability=StreamAvailability.CAPTURED, artifactId="video", metadataArtifactId="camera", cameraId="0", codec="H264", cameraTimestampClockDomainId="camera_clock", containerTimestampClockDomainId="video_clock", captureResultCount=pts.size.toLong(), capability=CameraCapabilityRecord("0","BACK","LIMITED","UNKNOWN",0)))
        File(session,"manifest.json").writeText(ManifestJsonCodec.encode(manifest)); return Fixture(session,video,readPts(video))
    }

    private fun submit(session: File): SubmitScientificExecutionResult {
        val config = ScientificPipelineConfiguration(gateAlgorithmVersions=(1..8).associate { "gate$it" to "raw-media-smoke" })
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config)
        assertTrue("admission=$admission", admission is SubmitScientificAdmission.Accepted)
        return SubmitSafeScientificExecutor.production().execute((admission as SubmitScientificAdmission.Accepted).request)
    }

    /** Test-only observer for the coordinator's otherwise-redacted pipeline throwable. */
    private fun caughtPipelineDiagnostic(session: File): String {
        val config = ScientificPipelineConfiguration(gateAlgorithmVersions=(1..8).associate { "gate$it" to "raw-media-smoke" })
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config)
        val request = (admission as? SubmitScientificAdmission.Accepted)?.request
            ?: return "observer_admission=$admission"
        val outcome = try {
            val type = Class.forName("org.framechanics.app.production.ProductionRawPipeline")
            val instance = type.getField("INSTANCE").get(null)
            val execute = type.getDeclaredMethod("execute", SubmitScientificExecutionRequest::class.java).apply { isAccessible = true }
            execute.invoke(instance, request)
            "direct_pipeline_returned_without_throwing"
        } catch (error: java.lang.reflect.InvocationTargetException) {
            describeThrowable(error.targetException ?: error)
        } catch (error: Throwable) {
            describeThrowable(error)
        }
        val typed = File(requireNotNull(session.parentFile), "derived_scientific/typed_camera_evidence").walkTopDown()
            .filter { it.isFile && it.extension == "json" }.mapNotNull { file -> runCatching {
                org.framechanics.app.lineage.TypedEvidenceCodec.decode(file.readText())
            }.getOrNull() }.filter { it.sessionId == session.name }
            .map { "${it.kind.name}:${it.evidenceId}" }.sorted().toList()
        return "$outcome; typed_artifacts=$typed"
    }

    private fun describeThrowable(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(8)
            .joinToString(" <- ") { "${it.javaClass.name}:${it.message}" }
        val frame = error.stackTrace.firstOrNull { it.className.startsWith("org.framechanics.") }
        return "exception_chain=$chain; first_frame=$frame"
    }

    private fun encode(target: File): List<Long> {
        val pts = listOf(0L, 33_000L, 71_000L, 108_000L, 154_000L, 201_000L); val width=160; val height=120
        val format=MediaFormat.createVideoFormat("video/avc",width,height).apply { setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar); setInteger(MediaFormat.KEY_BIT_RATE,250_000); setInteger(MediaFormat.KEY_FRAME_RATE,30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1) }
        val codec=MediaCodec.createEncoderByType("video/avc"); val muxer=MediaMuxer(target.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); var track=-1; var started=false
        try { codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start(); val info=MediaCodec.BufferInfo(); var input=0; var eos=false
            while (!eos) { if (input < pts.size) { val i=codec.dequeueInputBuffer(10_000); if(i>=0){ val b=codec.getInputBuffer(i)!!; b.clear(); fillNv12(b,width,height,input); codec.queueInputBuffer(i,0,width*height*3/2,pts[input],0); input++ } } else { val i=codec.dequeueInputBuffer(10_000); if(i>=0){ codec.queueInputBuffer(i,0,0,pts.last()+33_000,MediaCodec.BUFFER_FLAG_END_OF_STREAM); input++ } }
                var out=codec.dequeueOutputBuffer(info,10_000); while(out>=0 || out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){ if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){ track=muxer.addTrack(codec.outputFormat); muxer.start(); started=true } else if(info.size>0){ assertTrue(started); codec.getOutputBuffer(out)!!.apply { position(info.offset); limit(info.offset+info.size) }; muxer.writeSampleData(track,codec.getOutputBuffer(out)!!,info) ; codec.releaseOutputBuffer(out,false); if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0) eos=true } else { codec.releaseOutputBuffer(out,false); if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)eos=true }; out=codec.dequeueOutputBuffer(info,0) }
            }
        } finally { codec.stop(); codec.release(); if(started)muxer.stop(); muxer.release() }
        return pts
    }
    private fun fillNv12(b: ByteBuffer,w:Int,h:Int,n:Int){ repeat(w*h){ b.put((32+(it+n*17)%160).toByte()) }; repeat(w*h/2){ b.put(if(n%2==0) 96.toByte() else 160.toByte()) } }
    private fun readPts(file:File):List<Long>{ val e=MediaExtractor(); return try{ e.setDataSource(file.absolutePath); val track=(0 until e.trackCount).first{e.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true}; e.selectTrack(track); buildList{ while(e.sampleTime>=0){add(e.sampleTime);e.advance()} } }finally{e.release()} }
}
