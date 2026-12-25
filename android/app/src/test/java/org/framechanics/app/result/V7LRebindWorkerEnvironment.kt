package org.framechanics.app.result

/** Test-only mirror of the explicit canonical-L worker environment contract. */
internal object V7LRebindWorkerEnvironment {
    const val instrumentationKey = "V7_INSTRUMENTATION_COMPONENT"

    fun instrumentation(environment: Map<String, String> = System.getenv()): String =
        requireNotNull(environment[instrumentationKey]) { "$instrumentationKey is required" }
}
