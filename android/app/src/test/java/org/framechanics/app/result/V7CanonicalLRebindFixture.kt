package org.framechanics.app.result

/** Approved ADMIN identity construction used only by canonical L12-L20 rebind controls. */
internal object V7CanonicalLRebindFixture {
    private val digest = "A".repeat(64)

    fun identity(): V7DurableOrchestrator.Identity = V7DurableOrchestrator.Identity(
        manifest = digest,
        rvRegistry = V7RvRegistryCatalog.adminPass10Binding().contentSha256,
        invariantRegistry = digest,
        binding = digest,
        snapshot = digest,
        ledger = digest,
        claim = digest,
    )
}
