package org.framechanics.app.capture

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PhysicalCaptureMediaInstrumentedTest {
    @Test
    fun capturedMp4ContainsDecodableAvcVideoAndNoAudioTrack() {
        val arguments = InstrumentationRegistry.getArguments()
        val sessionId = arguments.getString("session_id")
        assumeNotNull(sessionId)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionRoot = File(context.getExternalFilesDir(null), "sessions/$sessionId")
        val videoFile = File(sessionRoot, "raw/video_primary.mp4")
        assertTrue("Captured video does not exist: $videoFile", videoFile.isFile)
        assertTrue("Captured video is empty: $videoFile", videoFile.length() > 0)

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(videoFile.absolutePath)
            val trackFormats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val videoFormats = trackFormats.filter { format ->
                format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            }
            val audioFormats = trackFormats.filter { format ->
                format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }

            assertEquals("Gate 1 MP4 must contain one video track", 1, videoFormats.size)
            assertEquals("Gate 1 MP4 is video-only by design", 0, audioFormats.size)
            val videoFormat = videoFormats.single()
            assertEquals("video/avc", videoFormat.getString(MediaFormat.KEY_MIME))
            assertEquals(1920, videoFormat.getInteger(MediaFormat.KEY_WIDTH))
            assertEquals(1080, videoFormat.getInteger(MediaFormat.KEY_HEIGHT))
            assertTrue(
                "Video duration must be positive",
                videoFormat.getLong(MediaFormat.KEY_DURATION) > 0,
            )
        } finally {
            extractor.release()
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            assertNotNull("Android could not decode a frame from the captured MP4", frame)
            frame?.recycle()
        } finally {
            retriever.release()
        }
    }
}
