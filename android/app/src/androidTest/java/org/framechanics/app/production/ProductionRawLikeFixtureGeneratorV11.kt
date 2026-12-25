package org.framechanics.app.production

import android.content.Context
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import java.io.File

/** Raw-only metamorphic fixture operations for production_raw_like_v1_1. */
internal object ProductionRawLikeFixtureGeneratorV11 {
    const val ID = "production_raw_like_fixture_generator"
    const val VERSION = "1.1.1"
    enum class Transform { M1_PROVENANCE_ID_RENAME, M2_ASSOCIATION_METADATA_ORDER, M3_UNORDERED_METADATA_ORDER }
    data class Request(val transformedCaseId: String, val base: ProductionRawLikeFixtureGenerator.Plan, val transform: Transform)

    fun create(context: Context, request: Request): File {
        val base = ProductionRawLikeFixtureGenerator.create(context, request.base.copy(caseId = "${request.transformedCaseId}__raw_base"))
        val target = File(requireNotNull(base.parentFile).parentFile, "production_raw_like_v1_1/${request.transformedCaseId}")
        target.parentFile!!.mkdirs(); check(!target.exists()) { "Refusing to overwrite transformed fixture" }
        check(base.renameTo(target)) { "Unable to move raw fixture into v1.1 namespace" }
        val manifestFile = File(target, "manifest.json")
        // Gate-2 admission requires the manifest ID to match the transformed directory.  The
        // time origin is a raw timing declaration, so it is deliberately preserved.
        var manifest = ManifestJsonCodec.decode(manifestFile.readText()).copy(sessionId = target.name)
        manifest = when (request.transform) {
            Transform.M1_PROVENANCE_ID_RENAME -> renameProvenance(target, manifest)
            Transform.M2_ASSOCIATION_METADATA_ORDER -> reorderCameraMetadata(target, manifest)
            Transform.M3_UNORDERED_METADATA_ORDER -> manifest.copy(
                clockDomains = manifest.clockDomains.reversed(),
                clockRelations = manifest.clockRelations.reversed(),
                artifacts = manifest.artifacts.reversed(),
                capabilityProbes = manifest.capabilityProbes.toSortedMap(compareByDescending { it }),
            )
        }
        manifestFile.writeText(ManifestJsonCodec.encode(manifest))
        return target
    }

    private fun renameProvenance(session: File, manifest: org.framechanics.app.contract.SessionManifest): org.framechanics.app.contract.SessionManifest {
        val ids = manifest.artifacts.associate { it.artifactId to "m1_${it.artifactId}" }
        val renamed = manifest.artifacts.map { artifact ->
            val source = File(session, artifact.relativePath)
            val destination = File(session, "renamed/${artifact.relativePath.substringAfterLast('/')}")
            destination.parentFile!!.mkdirs(); check(source.renameTo(destination)) { "Unable to rename ${artifact.artifactId}" }
            artifact.copy(artifactId = ids.getValue(artifact.artifactId), relativePath = destination.relativeTo(session).path.replace('\\', '/'), byteLength = destination.length(), sha256 = IntegrityVerifier.sha256(destination))
        }
        return manifest.copy(
            artifacts = renamed,
            video = manifest.video.copy(artifactId = manifest.video.artifactId?.let(ids::getValue), metadataArtifactId = manifest.video.metadataArtifactId?.let(ids::getValue)),
            audio = manifest.audio.copy(artifactId = manifest.audio.artifactId?.let(ids::getValue), timestampArtifactId = manifest.audio.timestampArtifactId?.let(ids::getValue), configurationArtifactId = manifest.audio.configurationArtifactId?.let(ids::getValue)),
            sensors = manifest.sensors.map { it.copy(artifactId = it.artifactId?.let(ids::getValue)) },
        )
    }

    private fun reorderCameraMetadata(session: File, manifest: org.framechanics.app.contract.SessionManifest): org.framechanics.app.contract.SessionManifest {
        val id = requireNotNull(manifest.video.metadataArtifactId)
        val artifact = manifest.artifacts.single { it.artifactId == id }
        val file = File(session, artifact.relativePath)
        val rows = file.readLines()
        val starts = rows.filter { JSONObject(it).optString("record_type") == "CAPTURE_STARTED" }.reversed()
        val other = rows.filterNot { JSONObject(it).optString("record_type") == "CAPTURE_STARTED" }
        file.writeText((starts + other).joinToString("\n"))
        return manifest.copy(artifacts = manifest.artifacts.map {
            if (it.artifactId == id) it.copy(byteLength = file.length(), sha256 = IntegrityVerifier.sha256(file)) else it
        })
    }
}
