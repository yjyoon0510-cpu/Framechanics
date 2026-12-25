package org.framechanics.app.gate3.motion

import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.GlobalMotionEvidence
import org.framechanics.app.gate3.contract.GlobalMotionQuality
import org.framechanics.app.gate3.contract.MotionGroupObservation
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.visual.FeatureLink
import kotlin.math.hypot
import kotlin.math.max

data class MotionEvidenceOutput(
    val globalMotion: List<GlobalMotionEvidence>,
    val motionGroups: List<MotionGroupObservation>,
)

class MotionEvidenceBuilder {
    private data class ResidualLink(val link: FeatureLink, val rx: Double, val ry: Double)

    fun build(frames: List<DecodedFrameObservation>, links: List<FeatureLink>): MotionEvidenceOutput {
        val frameById = frames.associateBy { it.decodedFrameId }
        val linksByPair = links.groupBy { it.fromDecodedFrameId to it.toDecodedFrameId }
        val global = mutableListOf<GlobalMotionEvidence>()
        val groups = mutableListOf<MotionGroupObservation>()
        linksByPair.toSortedMap(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
            .forEach { (pair, pairLinks) ->
                val from = requireNotNull(frameById[pair.first])
                val to = requireNotNull(frameById[pair.second])
                val evidence = estimateGlobal(from, to, pairLinks)
                global += evidence
                groups += groupResidualMotion(to, pairLinks, evidence)
            }
        return MotionEvidenceOutput(global, addVisualOverlap(groups))
    }

    private fun estimateGlobal(
        from: DecodedFrameObservation,
        to: DecodedFrameObservation,
        links: List<FeatureLink>,
    ): GlobalMotionEvidence {
        if (links.size < MINIMUM_GLOBAL_LINKS) {
            return GlobalMotionEvidence(
                from.decodedFrameId, to.decodedFrameId, "TRANSLATION_2D_MEDIAN",
                null, null, null, null, null, null, links.map { it.trackletId }.sorted(),
                GlobalMotionQuality.INSUFFICIENT_EVIDENCE, false,
                listOf("Fewer than $MINIMUM_GLOBAL_LINKS accepted feature links", TRANSLATION_LIMITATION),
            )
        }
        val dx = median(links.map { it.toXPx - it.fromXPx })
        val dy = median(links.map { it.toYPx - it.fromYPx })
        val residuals = links.map { hypot((it.toXPx - it.fromXPx) - dx, (it.toYPx - it.fromYPx) - dy) }
        val medianResidual = median(residuals)
        val mad = median(residuals.map { kotlin.math.abs(it - medianResidual) })
        val threshold = max(1.5, medianResidual + 2.5 * max(mad, 0.1))
        val inlierFraction = residuals.count { it <= threshold }.toDouble() / links.size
        val coverage = spatialCoverage(links, from.analysisWidthPx, from.analysisHeightPx)
        val quality = when {
            links.size >= 12 && coverage >= 0.50 && inlierFraction >= 0.65 && medianResidual <= 1.25 ->
                GlobalMotionQuality.GOOD
            links.size >= 6 && coverage >= 0.25 && inlierFraction >= 0.50 && medianResidual <= 3.0 ->
                GlobalMotionQuality.DEGRADED
            else -> GlobalMotionQuality.POOR
        }
        return GlobalMotionEvidence(
            from.decodedFrameId,
            to.decodedFrameId,
            "TRANSLATION_2D_MEDIAN",
            dx,
            dy,
            medianResidual,
            mad,
            inlierFraction,
            coverage,
            links.map { it.trackletId }.distinct().sorted(),
            quality,
            quality == GlobalMotionQuality.GOOD || quality == GlobalMotionQuality.DEGRADED,
            buildList {
                add(TRANSLATION_LIMITATION)
                if (quality == GlobalMotionQuality.POOR) add("GLOBAL_MOTION_MODEL_POOR: residual or coverage test failed")
                if (coverage < 0.5) add("Feature support does not cover at least half of the 4x3 image grid")
            },
        )
    }

    private fun groupResidualMotion(
        frame: DecodedFrameObservation,
        links: List<FeatureLink>,
        global: GlobalMotionEvidence,
    ): List<MotionGroupObservation> {
        if (links.isEmpty()) return emptyList()
        if (!global.appliedToResidualMotion) {
            val unresolved = links.map { link ->
                ResidualLink(link, link.toXPx - link.fromXPx, link.toYPx - link.fromYPx)
            }
            val aggregate = makeGroup(
                "motion_group_${frame.decoderSequenceIndex}_unresolved_global",
                frame,
                unresolved,
                mapOf(
                    MotionSourceRole.NUISANCE_MOTION to 1.0,
                    MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
                ),
                "RAW_IMAGE_DISPLACEMENT_COHERENCE_UNCALIBRATED",
            )
            val localMotion = unresolved.filter { hypot(it.rx, it.ry) >= MINIMUM_RESIDUAL_MOTION_PX }
            val localGroups = coherentClusters(localMotion)
                .filter { it.size < unresolved.size }
                .mapIndexed { index, members ->
                    makeGroup(
                        "motion_group_${frame.decoderSequenceIndex}_unresolved_cluster_$index",
                        frame,
                        members,
                        mapOf(
                            MotionSourceRole.NUISANCE_MOTION to 1.0,
                            MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
                        ),
                        "RAW_IMAGE_DISPLACEMENT_COHERENCE_UNCALIBRATED",
                    )
                }
            return listOf(aggregate) + localGroups
        }
        val gx = global.translationXPx ?: 0.0
        val gy = global.translationYPx ?: 0.0
        val residualLinks = links.map { link ->
            ResidualLink(link, link.toXPx - link.fromXPx - gx, link.toYPx - link.fromYPx - gy)
        }
        val moving = residualLinks.filter { hypot(it.rx, it.ry) >= MINIMUM_RESIDUAL_MOTION_PX }
        val groups = mutableListOf<MotionGroupObservation>()
        val dominant = residualLinks.filter { hypot(it.rx, it.ry) < MINIMUM_RESIDUAL_MOTION_PX }
        if (dominant.size >= MINIMUM_GROUP_LINKS) {
            groups += makeGroup(
                "motion_group_${frame.decoderSequenceIndex}_dominant",
                frame,
                dominant,
                mapOf(
                    MotionSourceRole.DOMINANT_SCENE_MOTION to 1.0,
                    MotionSourceRole.BACKGROUND_CANDIDATE to 0.75,
                    MotionSourceRole.NUISANCE_MOTION to 0.25,
                ),
            )
        }
        coherentClusters(moving).forEachIndexed { index, members ->
            groups += makeGroup(
                "motion_group_${frame.decoderSequenceIndex}_$index",
                frame,
                members,
                mapOf(
                    MotionSourceRole.ANONYMOUS_BODY_CANDIDATE to 0.75,
                    MotionSourceRole.NUISANCE_MOTION to 0.50,
                    MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
                ),
            )
        }
        return groups
    }

    private fun coherentClusters(moving: List<ResidualLink>): List<List<ResidualLink>> {
        if (moving.isEmpty()) return emptyList()
        val parent = IntArray(moving.size) { it }
        fun find(value: Int): Int {
            var root = value
            while (parent[root] != root) root = parent[root]
            var cursor = value
            while (parent[cursor] != cursor) {
                val next = parent[cursor]
                parent[cursor] = root
                cursor = next
            }
            return root
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[max(ra, rb)] = minOf(ra, rb)
        }
        for (a in moving.indices) for (b in a + 1 until moving.size) {
            val spatial = hypot(moving[a].link.toXPx - moving[b].link.toXPx, moving[a].link.toYPx - moving[b].link.toYPx)
            val motion = hypot(moving[a].rx - moving[b].rx, moving[a].ry - moving[b].ry)
            if (spatial <= MAXIMUM_GROUP_SPATIAL_DISTANCE_PX && motion <= MAXIMUM_GROUP_MOTION_DIFFERENCE_PX) {
                union(a, b)
            }
        }
        return moving.indices.groupBy(::find).values
            .map { indices -> indices.map { moving[it] } }
            .filter { it.size >= MINIMUM_GROUP_LINKS }
            .sortedWith(compareBy<List<ResidualLink>> { it.minOf { row -> row.link.toXPx } }
                .thenBy { it.minOf { row -> row.link.toYPx } })
    }

    private fun makeGroup(
        id: String,
        frame: DecodedFrameObservation,
        members: List<ResidualLink>,
        roleScores: Map<MotionSourceRole, Double>,
        coherenceSemantics: String = "RELATIVE_RESIDUAL_MOTION_COHERENCE_UNCALIBRATED",
    ): MotionGroupObservation {
        val links = members.map { it.link }
        val residualX = members.map { it.rx }
        val residualY = members.map { it.ry }
        val centerX = links.map { it.toXPx }.average()
        val centerY = links.map { it.toYPx }.average()
        val extent = links.maxOfOrNull { hypot(it.toXPx - centerX, it.toYPx - centerY) } ?: 0.0
        val rx = median(residualX)
        val ry = median(residualY)
        val dispersion = median(residualX.indices.map { hypot(residualX[it] - rx, residualY[it] - ry) })
        return MotionGroupObservation(
            id,
            frame.decodedFrameId,
            frame.decoderPresentationTimeUs,
            links.map { it.trackletId }.distinct().sorted(),
            centerX,
            centerY,
            extent,
            rx,
            ry,
            (1.0 / (1.0 + dispersion)).coerceIn(0.0, 1.0),
            coherenceSemantics,
            roleScores,
            Gate3WeightSemantics.RELATIVE_SCORE,
            emptyList(),
        )
    }

    private fun addVisualOverlap(groups: List<MotionGroupObservation>): List<MotionGroupObservation> {
        val byFrame = groups.groupBy { it.decodedFrameId }
        return groups.map { group ->
            val overlaps = byFrame[group.decodedFrameId].orEmpty().filter { other ->
                other.motionGroupId != group.motionGroupId &&
                    MotionSourceRole.ANONYMOUS_BODY_CANDIDATE in group.sourceRoleScores &&
                    MotionSourceRole.ANONYMOUS_BODY_CANDIDATE in other.sourceRoleScores &&
                    hypot(other.centerXPx - group.centerXPx, other.centerYPx - group.centerYPx) <=
                    other.extentRadiusPx + group.extentRadiusPx
            }.map { it.motionGroupId }.sorted()
            group.copy(visualOverlapGroupIds = overlaps)
        }
    }

    private fun spatialCoverage(links: List<FeatureLink>, width: Int, height: Int): Double {
        if (width <= 0 || height <= 0) return 0.0
        val occupied = links.map { link ->
            val column = (link.fromXPx / width * 4).toInt().coerceIn(0, 3)
            val row = (link.fromYPx / height * 3).toInt().coerceIn(0, 2)
            row * 4 + column
        }.toSet().size
        return occupied / 12.0
    }

    private fun median(values: List<Double>): Double {
        require(values.isNotEmpty())
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    companion object {
        private const val MINIMUM_GLOBAL_LINKS = 6
        private const val MINIMUM_GROUP_LINKS = 3
        private const val MINIMUM_RESIDUAL_MOTION_PX = 1.25
        private const val MAXIMUM_GROUP_SPATIAL_DISTANCE_PX = 32.0
        private const val MAXIMUM_GROUP_MOTION_DIFFERENCE_PX = 2.5
        private const val TRANSLATION_LIMITATION =
            "Dominant translation is image-motion evidence only; it is not camera pose or a homography and cannot model parallax, zoom, rotation, or rolling shutter"
    }
}
