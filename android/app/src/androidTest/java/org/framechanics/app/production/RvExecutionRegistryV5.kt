package org.framechanics.app.production

import java.security.MessageDigest

/** Static V5 execution identity. It resolves contracts; it never invokes them. */
internal object RvExecutionRegistryV5 {
    enum class Surface { JVM_CASE, ANDROID_INSTRUMENTATION_CASE }
    data class Entry(val id: String, val ordinal: Int, val surface: Surface, val className: String, val methodName: String, val contractId: String) {
        val selector get() = "$className#$methodName"
        val contractSha256 get() = sha(contractId)
    }
    val entries = listOf(
        Entry("RV01", 1, Surface.ANDROID_INSTRUMENTATION_CASE, "org.framechanics.app.production.ProductionRawMediaInstrumentedTest", "rawSubmitReachesTypedGate4TerminalStateWithoutFabricatingAnEvent", "RAW_SUBMIT_TYPED_GATE4_NO_FABRICATION"),
        Entry("RV02", 2, Surface.JVM_CASE, "org.framechanics.app.production.ProductionWorldEventReachabilityTest", "production world bridge executes generalized event mixture and withholds mechanics", "WORLD_BRIDGE_EVENT_MIXTURE_MECHANICS_WITHHELD"),
        Entry("RV03", 3, Surface.JVM_CASE, "org.framechanics.app.production.ProductionGate4ContractIdentityTest", "RV03 production Gate 4 retains scientifically distinct ambiguous causes without top one collapse", "AMBIGUOUS_GATE4_CAUSE_RELATIVE_MIXTURE"),
        Entry("RV04", 4, Surface.ANDROID_INSTRUMENTATION_CASE, "org.framechanics.app.production.ProductionRawMediaInstrumentedTest", "rv04InsufficientWorldReachesTypedGate4RefusalWithoutEventOrMechanics", "INSUFFICIENT_WORLD_TYPED_GATE4_NO_FABRICATION"),
        Entry("RV05", 5, Surface.JVM_CASE, "org.framechanics.app.production.ProductionGate4ContractIdentityTest", "RV05 production Gate 4 retains distinct sequential event alternatives and their lineage", "MULTIPLE_GATE4_EVENT_ALTERNATIVES"),
        Entry("RV06", 6, Surface.JVM_CASE, "org.framechanics.app.result.ScientificCoordinatorValidationTest", "RV06 terminal refusal persists without partial scientific result", "TERMINAL_REFUSAL_PERSISTENCE_NOT_PARTIAL_RESULT"),
        Entry("RV07", 7, Surface.JVM_CASE, "org.framechanics.app.result.ScientificCoordinatorValidationTest", "RV07 terminal trace persistence roundtrip preserves semantic identity", "TERMINAL_TRACE_SEMANTIC_ROUNDTRIP"),
        Entry("RV08", 8, Surface.JVM_CASE, "org.framechanics.app.result.ScientificCoordinatorValidationTest", "RV08 altered terminal trace fails integrity readback", "TERMINAL_TRACE_ALTERED_BYTES_REJECTED_BEFORE_DECODE"),
        Entry("RV09", 9, Surface.JVM_CASE, "org.framechanics.app.production.ProductionTypedCameraEvidenceTest", "raw index binds clock association and unavailable calibration without selection or covariance", "RAW_TYPED_CLOCK_ASSOCIATION_NO_SELECTION_OR_COVARIANCE"),
        Entry("RV10", 10, Surface.ANDROID_INSTRUMENTATION_CASE, "org.framechanics.app.production.ProductionRawMediaInstrumentedTest", "generatedSessionTerminatesAtValidCurrentCameraWorldBoundary", "DEGRADED_MODALITY_CURRENT_BOUNDARY"),
    )
    fun requireExact(id: String, ordinal: Int, selector: String? = null): Entry {
        val entry = entries.singleOrNull { it.id == id } ?: throw IllegalArgumentException("UNKNOWN_RV_ID")
        require(entry.ordinal == ordinal) { "RV_ORDINAL_MISMATCH" }
        require(selector == null || selector == entry.selector) { "ARBITRARY_TARGET_REJECTED" }
        return entry
    }
    fun audit() {
        require(entries.size == 10 && entries.map { it.id } == (1..10).map { "RV%02d".format(it) }) { "RV_REGISTRY_CARDINALITY_OR_ORDER" }
        require(entries.map { it.selector }.distinct().size == 10) { "RV_SELECTOR_NOT_UNIQUE" }
        require(entries.map { it.contractId }.distinct().size == 10) { "RV_CONTRACT_NOT_UNIQUE" }
        require(entries.count { it.surface == Surface.JVM_CASE } == 7 && entries.count { it.surface == Surface.ANDROID_INSTRUMENTATION_CASE } == 3) { "RV_SURFACE_CLASSIFICATION_INVALID" }
    }
    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02X".format(it) }
}
