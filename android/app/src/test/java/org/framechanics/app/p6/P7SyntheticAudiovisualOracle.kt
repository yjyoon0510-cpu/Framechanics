package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.sin

/** Independent deterministic source of PTS, trajectories and PCM truth for P7 numerical tests. */
object P7SyntheticAudiovisualOracle {
    const val EVENT_US = 1_000_000L
    const val MASS_RATIO_A_OVER_B = 2.0
    const val RESTITUTION = 0.5
    val VARIABLE_PTS_US = longArrayOf(690_000L, 790_000L, 895_000L, 1_105_000L, 1_215_000L, 1_310_000L)

    fun isolatedTwoBody(
        idA: String = "body_a",
        idB: String = "body_b",
        spatialScale: Double = 1.0,
        timestampOffsetUs: Long = 0L,
        cameraVelocityX: Double = 0.0,
    ): List<P7TrackObservation> = VARIABLE_PTS_US.flatMap { time ->
        val relativeSeconds = (time - EVENT_US) / 1_000_000.0
        val pre = time < EVENT_US
        val ax = (if (pre) 10.0 * relativeSeconds else 4.0 * relativeSeconds) * spatialScale + cameraVelocityX * relativeSeconds
        val bx = (10.0 + if (pre) -2.0 * relativeSeconds else 10.0 * relativeSeconds) * spatialScale + cameraVelocityX * relativeSeconds
        listOf(
            P7TrackObservation(idA, time + timestampOffsetUs, ax, 0.0, 0.10, evidenceKind = P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS),
            P7TrackObservation(idB, time + timestampOffsetUs, bx, 0.0, 0.10, evidenceKind = P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS),
        )
    }

    fun candidate(timestampOffsetUs: Long = 0L, acoustic: Boolean = true) = P7TemporalCandidate(
        candidateId = "event_${EVENT_US + timestampOffsetUs}",
        lowerTimeUs = EVENT_US - 20_000L + timestampOffsetUs,
        upperTimeUs = EVENT_US + 20_000L + timestampOffsetUs,
        acousticCandidateId = if (acoustic) "audio_event" else null,
        audioSupport = if (acoustic) 0.8 else 0.0,
    )

    fun pcmWithImpulses(
        impulseFrames: List<Int>,
        amplitude: Double = 0.8,
        noiseAmplitude: Double = 0.003,
        frames: Int = 24_000,
        rate: Int = 8_000,
    ): Sequence<P6PcmChunk> = sequence {
        val samples = ShortArray(frames) { frame ->
            var value = noiseAmplitude * sin(2.0 * PI * 193.0 * frame / rate)
            impulseFrames.forEach { onset ->
                val delta = frame - onset
                if (delta in 0 until 24) value += amplitude * (1.0 - delta / 24.0)
            }
            (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        var offset = 0
        while (offset < samples.size) {
            val count = minOf(1_000, samples.size - offset)
            yield(P6PcmChunk(offset.toLong() * 1_000_000L / rate, rate, 1, samples.copyOfRange(offset, offset + count)))
            offset += count
        }
    }
}
