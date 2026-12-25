package org.framechanics.app.result

/** Final V7 adapter boundary: outcome is evidence, never process exit alone. */
enum class V7AdapterOutcome { PASS, CONTRACT_FAIL, INFRASTRUCTURE_ERROR, INTERRUPTED_UNCOMMITTED }
enum class V7ExecutionSurface { JVM, ANDROID_DIRECT_INSTRUMENTATION }
data class V7RvEntry(val id:String,val ordinal:Int,val surface:V7ExecutionSurface,val entrypoint:String,val contract:String)
data class V7AdapterResult(val targetId:String,val entrypoint:String,val surface:V7ExecutionSurface,val runId:String,val attempt:Int,val outcome:V7AdapterOutcome,val diagnostic:String,val evidenceSha256:String?)
fun interface V7RvAdapter { fun execute(entry:V7RvEntry,runId:String,attempt:Int):V7AdapterResult }
fun interface V7InvariantAdapter { fun execute(entry:InvariantExecutionRegistryV7.Entry,runId:String,attempt:Int):V7InvariantRecord }

object V7RvExecutionRegistry {
    val entries=listOf(
        V7RvEntry("RV01",1,V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#rawSubmitReachesTypedGate4TerminalStateWithoutFabricatingAnEvent","RAW_SUBMIT_TYPED_GATE4_NO_FABRICATION"),
        V7RvEntry("RV02",2,V7ExecutionSurface.JVM,"org.framechanics.app.production.ProductionWorldEventReachabilityTest#production world bridge executes generalized event mixture and withholds mechanics","WORLD_BRIDGE_EVENT_MIXTURE_MECHANICS_WITHHELD"),
        V7RvEntry("RV03",3,V7ExecutionSurface.JVM,"org.framechanics.app.production.ProductionGate4ContractIdentityTest#RV03 production Gate 4 retains scientifically distinct ambiguous causes without top one collapse","AMBIGUOUS_GATE4_CAUSE_RELATIVE_MIXTURE"),
        V7RvEntry("RV04",4,V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#rv04InsufficientWorldReachesTypedGate4RefusalWithoutEventOrMechanics","INSUFFICIENT_WORLD_TYPED_GATE4_NO_FABRICATION"),
        V7RvEntry("RV05",5,V7ExecutionSurface.JVM,"org.framechanics.app.production.ProductionGate4ContractIdentityTest#RV05 production Gate 4 retains distinct sequential event alternatives and their lineage","MULTIPLE_GATE4_EVENT_ALTERNATIVES"),
        V7RvEntry("RV06",6,V7ExecutionSurface.JVM,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV06 terminal refusal persists without partial scientific result","TERMINAL_REFUSAL_PERSISTENCE_NOT_PARTIAL_RESULT"),
        V7RvEntry("RV07",7,V7ExecutionSurface.JVM,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV07 terminal trace persistence roundtrip preserves semantic identity","TERMINAL_TRACE_SEMANTIC_ROUNDTRIP"),
        V7RvEntry("RV08",8,V7ExecutionSurface.JVM,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV08 altered terminal trace fails integrity readback","TERMINAL_TRACE_ALTERED_BYTES_REJECTED_BEFORE_DECODE"),
        V7RvEntry("RV09",9,V7ExecutionSurface.JVM,"org.framechanics.app.production.ProductionTypedCameraEvidenceTest#raw index binds clock association and unavailable calibration without selection or covariance","RAW_TYPED_CLOCK_ASSOCIATION_NO_SELECTION_OR_COVARIANCE"),
        V7RvEntry("RV10",10,V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#generatedSessionTerminatesAtValidCurrentCameraWorldBoundary","DEGRADED_MODALITY_CURRENT_BOUNDARY"))
    private val requiredIds = (1..10).map { "RV%02d".format(it) }

    /**
     * Closed validation surface for the frozen RV registry.  Candidate input is
     * limited to validation: execution always resolves the immutable [entries]
     * through [resolve], so validation probes cannot install an alternate route.
     */
    fun checked(candidate: List<V7RvEntry> = entries): List<V7RvEntry> = candidate.also {
        require(it.size == requiredIds.size) { "RV_REGISTRY_CARDINALITY_INVALID" }
        require(it.map { entry -> entry.id }.distinct().size == requiredIds.size) { "RV_REGISTRY_ID_DUPLICATE" }
        require(it.map { entry -> entry.id } == requiredIds) { "RV_REGISTRY_ID_ORDER_INVALID" }
        require(it.map { entry -> entry.ordinal } == (1..10).toList()) { "RV_REGISTRY_ORDINAL_INVALID" }
        require(it.count { entry -> entry.surface == V7ExecutionSurface.JVM } == 7) { "RV_REGISTRY_JVM_SURFACE_INVALID" }
        require(it.count { entry -> entry.surface == V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION } == 3) { "RV_REGISTRY_ANDROID_SURFACE_INVALID" }
        require(it.map { entry -> entry.entrypoint }.distinct().size == requiredIds.size) { "RV_REGISTRY_ENTRYPOINT_DUPLICATE" }
        require(it.map { entry -> entry.contract }.distinct().size == requiredIds.size) { "RV_REGISTRY_CONTRACT_DUPLICATE" }
        require(it.all { entry -> entry.entrypoint.split("#", limit = 2).let { parts -> parts.size == 2 && parts.all(String::isNotBlank) } }) { "RV_REGISTRY_ENTRYPOINT_INVALID" }
    }

    /** Resolves only a frozen identity after the final validator has accepted it. */
    fun resolve(id: String): V7RvEntry = checked().singleOrNull { entry -> entry.id == id }
        ?: throw IllegalArgumentException("RV_ID_UNRESOLVED:$id")
}

/** Separate ADMIN-only target; it is never an RV01-RV10 callback. */
object V7AdminRvExecutionRegistry {
    val entry = V7RvEntry("ADMIN_RV_JVM_PASS", 1, V7ExecutionSurface.JVM,
        "org.framechanics.app.result.V7AdminJvmTargets#passTarget", "ADMIN_ORDERING_JVM_PASS")
    fun checked() = entry.also { require(it.id == "ADMIN_RV_JVM_PASS" && it.ordinal == 1 && it.surface == V7ExecutionSurface.JVM) }
}
