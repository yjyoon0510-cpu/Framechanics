package org.framechanics.app.result

/** Approved ADMIN identity construction used only by canonical E05-E10 and E12-E14 rebind controls. */
internal object V7CanonicalERebindFixture {
    private val digest = "A".repeat(64)

    fun identity(manifest: String = digest, binding: String = digest): V7DurableOrchestrator.Identity = V7DurableOrchestrator.Identity(
        manifest = manifest,
        rvRegistry = V7RvRegistryCatalog.adminPass10Binding().contentSha256,
        invariantRegistry = digest,
        binding = binding,
        snapshot = digest,
        ledger = digest,
        claim = digest,
    )
}
