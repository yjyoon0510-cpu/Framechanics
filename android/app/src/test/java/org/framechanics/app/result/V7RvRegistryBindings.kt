package org.framechanics.app.result

import java.security.MessageDigest

/**
 * Closed, versioned registry catalog for the sole durable V7 RV lifecycle.
 * The run identity stores [contentSha256], which authenticates this binding's
 * ID, ordered entries, contracts, surfaces, and callback identities.
 */
data class V7RvRegistryBinding(val id: String, val entries: List<V7RvEntry>) {
    val contentSha256: String = sha(canonical())
    val callbackIdentities: Set<String> = entries.map { "${it.surface}:${it.entrypoint}" }.toSet()

    init {
        require(id.matches(Regex("[A-Z0-9_]+_V[0-9]+"))) { "RV_REGISTRY_BINDING_ID_INVALID" }
        require(entries.size == 10) { "RV_REGISTRY_BINDING_CARDINALITY_INVALID" }
        require(entries.map { it.ordinal } == (1..10).toList()) { "RV_REGISTRY_BINDING_ORDINAL_INVALID" }
        require(entries.map { it.id }.distinct().size == 10) { "RV_REGISTRY_BINDING_ID_DUPLICATE" }
        require(entries.map { it.contract }.distinct().size == 10) { "RV_REGISTRY_BINDING_CONTRACT_DUPLICATE" }
        require(entries.all { entry -> entry.entrypoint.split("#", limit = 2).let { it.size == 2 && it.all(String::isNotBlank) } }) {
            "RV_REGISTRY_BINDING_ENTRYPOINT_INVALID"
        }
    }

    private fun canonical() = buildString {
        append("V7_RV_REGISTRY_BINDING_V1|").append(id)
        entries.forEach { entry ->
            append('|').append(entry.ordinal).append('|').append(entry.id).append('|')
                .append(entry.contract).append('|').append(entry.surface.name).append('|').append(entry.entrypoint)
        }
    }

    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02X".format(it) }
}

/** Only these immutable bindings may be selected by a durable run identity. */
object V7RvRegistryCatalog {
    const val PRODUCTION_ID = "V7_FROZEN_PRODUCTION_RV_V1"
    const val ADMIN_PASS10_ID = "V7_ADMIN_SURROGATE_PASS10_MIXED_V1"
    const val ADMIN_CONTRACT_FAIL10_ID = "V7_ADMIN_SURROGATE_CONTRACT_FAIL10_V1"

    private val production = V7RvRegistryBinding(PRODUCTION_ID, V7RvExecutionRegistry.checked())
    private val adminPass10 = V7RvRegistryBinding(
        ADMIN_PASS10_ID,
        listOf(
            admin("ARV01", 1, V7ExecutionSurface.JVM),
            admin("ARV02", 2, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            admin("ARV03", 3, V7ExecutionSurface.JVM),
            admin("ARV04", 4, V7ExecutionSurface.JVM),
            admin("ARV05", 5, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            admin("ARV06", 6, V7ExecutionSurface.JVM),
            admin("ARV07", 7, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            admin("ARV08", 8, V7ExecutionSurface.JVM),
            admin("ARV09", 9, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            admin("ARV10", 10, V7ExecutionSurface.JVM),
        ),
    )
    /** Closed ADMIN-only negative-verification binding; never a positive shadow registry. */
    private val adminContractFail10 = V7RvRegistryBinding(
        ADMIN_CONTRACT_FAIL10_ID,
        listOf(
            V7RvEntry("FRV01", 1, V7ExecutionSurface.JVM, "org.framechanics.app.result.V7AdminJvmTargets#contractFailTarget", "ADMIN_SURROGATE_CONTRACT_FAIL10_FRV01"),
            failPass("FRV02", 2, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION), failPass("FRV03", 3, V7ExecutionSurface.JVM),
            failPass("FRV04", 4, V7ExecutionSurface.JVM), failPass("FRV05", 5, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            failPass("FRV06", 6, V7ExecutionSurface.JVM), failPass("FRV07", 7, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION),
            failPass("FRV08", 8, V7ExecutionSurface.JVM), failPass("FRV09", 9, V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION), failPass("FRV10", 10, V7ExecutionSurface.JVM),
        ),
    )
    private val catalog = listOf(production, adminPass10, adminContractFail10)

    init {
        require(catalog.map { it.id }.distinct().size == catalog.size) { "RV_REGISTRY_CATALOG_ID_DUPLICATE" }
        require(catalog.map { it.contentSha256 }.distinct().size == catalog.size) { "RV_REGISTRY_CATALOG_CONTENT_DUPLICATE" }
        require(production.entries == V7RvExecutionRegistry.checked()) { "FROZEN_PRODUCTION_RV_REGISTRY_CHANGED" }
        require(production.callbackIdentities.intersect(adminPass10.callbackIdentities).isEmpty() && production.callbackIdentities.intersect(adminContractFail10.callbackIdentities).isEmpty()) {
            "ADMIN_SURROGATE_CALLBACK_IDENTITY_OVERLAP"
        }
    }

    fun productionBinding(): V7RvRegistryBinding = production
    fun adminPass10Binding(): V7RvRegistryBinding = adminPass10
    fun adminContractFail10Binding(): V7RvRegistryBinding = adminContractFail10

    fun resolve(kind: V7DurableOrchestrator.RunKind, contentSha256: String): V7RvRegistryBinding {
        val binding = catalog.singleOrNull { it.contentSha256 == contentSha256 }
            ?: throw IllegalArgumentException("RV_REGISTRY_BINDING_UNKNOWN")
        return when (kind) {
            V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN ->
                if (binding === production) binding else throw IllegalArgumentException("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY")
            V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN ->
                if (binding === adminPass10 || binding === adminContractFail10) binding else throw IllegalArgumentException("ADMIN_RUN_REQUIRES_APPROVED_SURROGATE_RV_REGISTRY")
        }
    }

    private fun admin(id: String, ordinal: Int, surface: V7ExecutionSurface): V7RvEntry = V7RvEntry(
        id = id,
        ordinal = ordinal,
        surface = surface,
        entrypoint = when (surface) {
            V7ExecutionSurface.JVM -> "org.framechanics.app.result.V7AdminJvmTargets#passTarget"
            V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION -> "org.framechanics.app.result.V7AdminAndroidTargets#passTarget"
        },
        contract = "ADMIN_SURROGATE_PASS10_${id}",
    )

    private fun failPass(id: String, ordinal: Int, surface: V7ExecutionSurface): V7RvEntry = V7RvEntry(
        id = id, ordinal = ordinal, surface = surface,
        entrypoint = when (surface) {
            V7ExecutionSurface.JVM -> "org.framechanics.app.result.V7AdminJvmTargets#passTarget"
            V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION -> "org.framechanics.app.result.V7AdminAndroidTargets#passTarget"
        },
        contract = "ADMIN_SURROGATE_CONTRACT_FAIL10_${id}",
    )
}
