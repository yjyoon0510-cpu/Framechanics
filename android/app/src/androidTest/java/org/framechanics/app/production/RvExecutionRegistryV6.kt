package org.framechanics.app.production

/** Immutable V6 execution registry.  Callers supply no target selector. */
internal object RvExecutionRegistryV6 {
    enum class RunKind { REAL_SCIENTIFIC_RUN, ADMIN_SHADOW_RUN }
    enum class Surface { JVM_CASE, ANDROID_INSTRUMENTATION_CASE }
    data class Entry(val id:String, val ordinal:Int, val surface:Surface, val selector:String, val contract:String)

    val real = listOf(
        Entry("RV01",1,Surface.ANDROID_INSTRUMENTATION_CASE,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#rawSubmitReachesTypedGate4TerminalStateWithoutFabricatingAnEvent","RAW_SUBMIT_TYPED_GATE4_NO_FABRICATION"),
        Entry("RV02",2,Surface.JVM_CASE,"org.framechanics.app.production.ProductionWorldEventReachabilityTest#production world bridge executes generalized event mixture and withholds mechanics","WORLD_BRIDGE_EVENT_MIXTURE_MECHANICS_WITHHELD"),
        Entry("RV03",3,Surface.JVM_CASE,"org.framechanics.app.production.ProductionGate4ContractIdentityTest#RV03 production Gate 4 retains scientifically distinct ambiguous causes without top one collapse","AMBIGUOUS_GATE4_CAUSE_RELATIVE_MIXTURE"),
        Entry("RV04",4,Surface.ANDROID_INSTRUMENTATION_CASE,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#rv04InsufficientWorldReachesTypedGate4RefusalWithoutEventOrMechanics","INSUFFICIENT_WORLD_TYPED_GATE4_NO_FABRICATION"),
        Entry("RV05",5,Surface.JVM_CASE,"org.framechanics.app.production.ProductionGate4ContractIdentityTest#RV05 production Gate 4 retains distinct sequential event alternatives and their lineage","MULTIPLE_GATE4_EVENT_ALTERNATIVES"),
        Entry("RV06",6,Surface.JVM_CASE,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV06 terminal refusal persists without partial scientific result","TERMINAL_REFUSAL_PERSISTENCE_NOT_PARTIAL_RESULT"),
        Entry("RV07",7,Surface.JVM_CASE,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV07 terminal trace persistence roundtrip preserves semantic identity","TERMINAL_TRACE_SEMANTIC_ROUNDTRIP"),
        Entry("RV08",8,Surface.JVM_CASE,"org.framechanics.app.result.ScientificCoordinatorValidationTest#RV08 altered terminal trace fails integrity readback","TERMINAL_TRACE_ALTERED_BYTES_REJECTED_BEFORE_DECODE"),
        Entry("RV09",9,Surface.JVM_CASE,"org.framechanics.app.production.ProductionTypedCameraEvidenceTest#raw index binds clock association and unavailable calibration without selection or covariance","RAW_TYPED_CLOCK_ASSOCIATION_NO_SELECTION_OR_COVARIANCE"),
        Entry("RV10",10,Surface.ANDROID_INSTRUMENTATION_CASE,"org.framechanics.app.production.ProductionRawMediaInstrumentedTest#generatedSessionTerminatesAtValidCurrentCameraWorldBoundary","DEGRADED_MODALITY_CURRENT_BOUNDARY")
    )
    /* These are mechanics-only and are deliberately disjoint from RV IDs. */
    val shadow = listOf(
        Entry("SURROGATE_JVM_PASS",1,Surface.JVM_CASE,"org.framechanics.app.production.V6SurrogateJvmTest#surrogateJvmPass","ADMIN_SURROGATE_PASS"),
        Entry("SURROGATE_ANDROID_PASS",2,Surface.ANDROID_INSTRUMENTATION_CASE,"org.framechanics.app.production.V6SurrogateAndroidTest#surrogateAndroidPass","ADMIN_SURROGATE_PASS"),
        Entry("SURROGATE_JVM_FAIL",3,Surface.JVM_CASE,"org.framechanics.app.production.V6SurrogateJvmTest#surrogateJvmFail","ADMIN_SURROGATE_EXPECTED_FAIL"),
        Entry("SURROGATE_ANDROID_FAIL",4,Surface.ANDROID_INSTRUMENTATION_CASE,"org.framechanics.app.production.V6SurrogateAndroidTest#surrogateAndroidFail","ADMIN_SURROGATE_EXPECTED_FAIL"),
        Entry("SURROGATE_INTERRUPT_BEFORE_COMMIT",5,Surface.JVM_CASE,"org.framechanics.app.production.V6SurrogateJvmTest#surrogateInterruptBeforeCommit","ADMIN_SURROGATE_REPLAY")
    )
    fun entries(kind:RunKind)=if(kind==RunKind.REAL_SCIENTIFIC_RUN) real else shadow
    fun next(kind:RunKind, ordinal:Int)=entries(kind).singleOrNull { it.ordinal==ordinal }
        ?: throw IllegalStateException("NO_REGISTERED_NEXT_TARGET")
    fun audit() {
        check(real.map { it.id } == (1..10).map { "RV%02d".format(it) })
        check(real.map { it.ordinal } == (1..10).toList())
        check(real.count { it.surface==Surface.JVM_CASE }==7 && real.count { it.surface==Surface.ANDROID_INSTRUMENTATION_CASE }==3)
        check((real+shadow).map { it.selector }.toSet().size==15)
        check(shadow.none { it.id.startsWith("RV") || it.selector in real.map { r->r.selector } })
    }
}
