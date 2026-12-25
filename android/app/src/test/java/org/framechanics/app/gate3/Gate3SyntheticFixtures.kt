package org.framechanics.app.gate3

import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.MotionGroupObservation
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.visual.FeatureLink
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.TrackingFrameInput
import kotlin.math.roundToInt

internal fun gate3Frame(index: Int, width: Int = 160, height: Int = 120): DecodedFrameObservation =
    DecodedFrameObservation(
        decodedFrameId = "frame_$index",
        decoderSequenceIndex = index.toLong(),
        decoderPresentationTimeUs = index * 33_333L,
        gate2SampleIds = listOf("video_sample_$index"),
        sampleIdentityStatus = DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE,
        sourceWidthPx = width,
        sourceHeightPx = height,
        analysisWidthPx = width,
        analysisHeightPx = height,
        sourceToAnalysisScaleX = 1.0,
        sourceToAnalysisScaleY = 1.0,
        qualityLevel = org.framechanics.app.gate3.contract.ObservationQualityLevel.GOOD,
        blurScore = 0.2,
        qualityFlags = emptyList(),
    )

internal fun texturedFrame(
    index: Int,
    width: Int = 160,
    height: Int = 120,
    globalX: Int = 0,
    globalY: Int = 0,
    bodies: List<SyntheticBodyRaster> = emptyList(),
    contrast: Double = 1.0,
    illuminationOffset: Int = 0,
    noiseAmplitude: Int = 0,
    quantizationStep: Int = 1,
    blurRadius: Int = 0,
): TrackingFrameInput {
    val pixels = ByteArray(width * height)
    for (y in 0 until height) for (x in 0 until width) {
        val sx = x - globalX
        val sy = y - globalY
        val checker = (((sx / 12) xor (sy / 10)) and 1) * 24
        var coordinateHash = (sx * 73_856_093) xor (sy * 19_349_663) xor ((sx + sy) * 83_492_791)
        coordinateHash = (coordinateHash xor (coordinateHash ushr 16)) * -2_048_144_789
        coordinateHash = (coordinateHash xor (coordinateHash ushr 13)) * -1_028_477_387
        coordinateHash = coordinateHash xor (coordinateHash ushr 16)
        val localTexture = (coordinateHash ushr 24) and 127
        val value = (35 + checker + localTexture).coerceIn(0, 255)
        pixels[y * width + x] = value.toByte()
    }
    bodies.forEach { body ->
        val centerX = (body.startX + body.velocityX * index).roundToInt()
        val centerY = (body.startY + body.velocityY * index).roundToInt()
        if (index in body.hiddenFrames) return@forEach
        for (y in centerY - body.radius..centerY + body.radius) for (x in centerX - body.radius..centerX + body.radius) {
            if (x !in 0 until width || y !in 0 until height) continue
            val localX = x - centerX
            val localY = y - centerY
            val value = if ((((localX + body.radius) / 3) xor ((localY + body.radius) / 3)) and 1 == 0) 225 else 105
            pixels[y * width + x] = value.toByte()
        }
    }
    for (pixelIndex in pixels.indices) {
        val base = pixels[pixelIndex].toInt() and 0xff
        val noise = if (noiseAmplitude == 0) 0 else {
            val hash = (pixelIndex * 1_103_515_245L + index * 12_345L + 97L) ushr 16
            (hash % (2L * noiseAmplitude + 1L)).toInt() - noiseAmplitude
        }
        var adjusted = ((base - 128) * contrast + 128 + illuminationOffset + noise).roundToInt().coerceIn(0, 255)
        if (quantizationStep > 1) adjusted = adjusted / quantizationStep * quantizationStep
        pixels[pixelIndex] = adjusted.toByte()
    }
    val finalPixels = if (blurRadius <= 0) pixels else boxBlur(pixels, width, height, blurRadius)
    return TrackingFrameInput(gate3Frame(index, width, height), GrayFrame(width, height, finalPixels))
}

private fun boxBlur(input: ByteArray, width: Int, height: Int, radius: Int): ByteArray {
    val output = ByteArray(input.size)
    for (y in 0 until height) for (x in 0 until width) {
        var sum = 0
        var count = 0
        for (oy in -radius..radius) for (ox in -radius..radius) {
            val sx = (x + ox).coerceIn(0, width - 1)
            val sy = (y + oy).coerceIn(0, height - 1)
            sum += input[sy * width + sx].toInt() and 0xff
            count += 1
        }
        output[y * width + x] = (sum / count).toByte()
    }
    return output
}

internal data class SyntheticBodyRaster(
    val startX: Double,
    val startY: Double,
    val velocityX: Double,
    val velocityY: Double,
    val radius: Int = 10,
    val hiddenFrames: Set<Int> = emptySet(),
)

internal fun syntheticFeatureLinks(
    from: DecodedFrameObservation,
    to: DecodedFrameObservation,
    motions: List<Pair<Double, Double>>,
): List<FeatureLink> = motions.mapIndexed { index, (dx, dy) ->
    val x = 10.0 + (index % 4) * 42.0
    val y = 10.0 + (index / 4) * 45.0
    FeatureLink(
        trackletId = "tracklet_$index",
        fromFeatureObservationId = "feature_${from.decoderSequenceIndex}_$index",
        toFeatureObservationId = "feature_${to.decoderSequenceIndex}_$index",
        fromDecodedFrameId = from.decodedFrameId,
        toDecodedFrameId = to.decodedFrameId,
        fromPresentationTimeUs = from.decoderPresentationTimeUs,
        toPresentationTimeUs = to.decoderPresentationTimeUs,
        fromXPx = x,
        fromYPx = y,
        toXPx = x + dx,
        toYPx = y + dy,
        patchResidual = 0.01,
        reverseErrorPx = 0.1,
    )
}

internal fun syntheticMotionGroup(
    id: String,
    frame: DecodedFrameObservation,
    x: Double,
    y: Double,
    dx: Double,
    trackletPrefix: String,
    overlap: List<String> = emptyList(),
): MotionGroupObservation = MotionGroupObservation(
    motionGroupId = id,
    decodedFrameId = frame.decodedFrameId,
    presentationTimeUs = frame.decoderPresentationTimeUs,
    supportingTrackletIds = List(4) { "$trackletPrefix$it" },
    centerXPx = x,
    centerYPx = y,
    extentRadiusPx = 8.0,
    residualMotionXPx = dx,
    residualMotionYPx = 0.0,
    coherenceScore = 0.9,
    coherenceSemantics = "SYNTHETIC_RELATIVE_SCORE",
    sourceRoleScores = mapOf(
        MotionSourceRole.ANONYMOUS_BODY_CANDIDATE to 0.9,
        MotionSourceRole.NUISANCE_MOTION to 0.1,
        MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
    ),
    weightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
    visualOverlapGroupIds = overlap,
)
