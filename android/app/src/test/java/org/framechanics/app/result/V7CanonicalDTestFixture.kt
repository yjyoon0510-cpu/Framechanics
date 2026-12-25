package org.framechanics.app.result

/** Shared ADMIN identity construction for canonical D controls. */
internal object V7CanonicalDTestFixture {
    private val digest = "A".repeat(64)

    fun identity(binding: String = digest): V7DurableOrchestrator.Identity = V7DurableOrchestrator.Identity(
        manifest = digest,
        rvRegistry = V7RvRegistryCatalog.adminPass10Binding().contentSha256,
        invariantRegistry = digest,
        binding = binding,
        snapshot = digest,
        ledger = digest,
        claim = digest,
    )

    fun legacyRegistryIdentity(): V7DurableOrchestrator.Identity = V7DurableOrchestrator.Identity(
        manifest = digest,
        rvRegistry = digest,
        invariantRegistry = digest,
        binding = digest,
        snapshot = digest,
        ledger = digest,
        claim = digest,
    )
}
