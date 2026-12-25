package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RG01-RG12: focused controls for the final, identity-bound durable RV lifecycle. */
class V7VersionedRvRegistryDispatchTest {
    @Test fun rg01_PRODUCTION_RUN_RESOLVES_ONLY_FROZEN_PRODUCTION_REGISTRY() = withEngine("rg01") { engine, root ->
        val identity = identity(V7RvRegistryCatalog.productionBinding())
        engine.create("rg01", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, identity)
        assertEquals(V7RvRegistryCatalog.PRODUCTION_ID, engine.resolvedRvRegistry("rg01", identity).id)
        assertEquals("95063BD5E9D06ACE33900F3A27BE1BB7CA3BA0D3BEBE32B8981B5BF00A83381C", engine.resolvedRvRegistry("rg01", identity).contentSha256)
        root.deleteRecursively()
    }

    @Test fun rg02_ADMIN_RUN_RESOLVES_BOUND_PASS10_SURROGATE_REGISTRY() = withEngine("rg02") { engine, root ->
        val identity = identity(V7RvRegistryCatalog.adminPass10Binding())
        engine.create("rg02", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        assertEquals(V7RvRegistryCatalog.ADMIN_PASS10_ID, engine.resolvedRvRegistry("rg02", identity).id)
        assertEquals("003837357C8C21C5CB9ABD24A07DF49164AB3665B56E6FF63B445F718214E861", engine.resolvedRvRegistry("rg02", identity).contentSha256)
        root.deleteRecursively()
    }

    @Test fun rg03_PASS10_SURROGATE_REGISTRY_HAS_EXACTLY_TEN_ORDERED_UNIQUE_ENTRIES() {
        val entries = V7RvRegistryCatalog.adminPass10Binding().entries
        assertEquals((1..10).map { "ARV%02d".format(it) }, entries.map { it.id })
        assertEquals((1..10).toList(), entries.map { it.ordinal })
        assertEquals(10, entries.map { it.contract }.distinct().size)
    }

    @Test fun rg04_PRODUCTION_AND_SURROGATE_CALLBACK_IDENTITY_SETS_ARE_DISJOINT() {
        assertTrue(V7RvRegistryCatalog.productionBinding().callbackIdentities.intersect(V7RvRegistryCatalog.adminPass10Binding().callbackIdentities).isEmpty())
    }

    @Test fun rg05_REAL_RUN_WITH_ADMIN_REGISTRY_REJECTED() = withEngine("rg05") { engine, root ->
        failure("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY") {
            engine.create("rg05", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, identity(V7RvRegistryCatalog.adminPass10Binding()))
        }
        root.deleteRecursively()
    }

    @Test fun rg06_ADMIN_RUN_WITH_PRODUCTION_REGISTRY_REJECTED() = withEngine("rg06") { engine, root ->
        failure("ADMIN_RUN_REQUIRES_APPROVED_SURROGATE_RV_REGISTRY") {
            engine.create("rg06", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity(V7RvRegistryCatalog.productionBinding()))
        }
        root.deleteRecursively()
    }

    @Test fun rg07_BOUND_REGISTRY_IDENTITY_SURVIVES_RECOVERY() = withEngine("rg07") { engine, root ->
        val identity = identity(V7RvRegistryCatalog.adminPass10Binding())
        engine.create("rg07", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize("rg07", identity)
        val restarted = V7DurableOrchestrator(root); restarted.recover("rg07", identity)
        assertEquals(V7RvRegistryCatalog.ADMIN_PASS10_ID, restarted.resolvedRvRegistry("rg07", identity).id)
        root.deleteRecursively()
    }

    @Test fun rg08_RECOVERY_WITH_DIFFERENT_REGISTRY_IDENTITY_REJECTED() = withEngine("rg08") { engine, root ->
        val bound = identity(V7RvRegistryCatalog.adminPass10Binding())
        engine.create("rg08", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, bound); engine.authorize("rg08", bound)
        failure("RECOVERY_BINDING_MISMATCH") { engine.recover("rg08", identity(V7RvRegistryCatalog.productionBinding())) }
        root.deleteRecursively()
    }

    @Test fun rg09_EXECUTE_NEXT_DERIVES_NEXT_ENTRY_FROM_BOUND_REGISTRY_WITHOUT_CALLER_OVERRIDE() = withEngine("rg09") { engine, root ->
        val identity = ready(engine, "rg09")
        val seen = mutableListOf<String>()
        val adapter = V7RvAdapter { entry, run, attempt ->
            seen += entry.id
            V7AdapterResult(entry.id, entry.entrypoint, entry.surface, run, attempt, V7AdapterOutcome.PASS, "surrogate", evidence(entry.id))
        }
        engine.executeNextRv("rg09", identity, adapter); engine.executeNextRv("rg09", identity, adapter)
        assertEquals(listOf("ARV01", "ARV02"), seen)
        assertEquals(3, engine.read("rg09").getInt("next_rv"))
        root.deleteRecursively()
    }

    @Test fun rg10_NINE_OF_TEN_SURROGATE_COMMITS_DO_NOT_COMPLETE_RV_STAGE() = withEngine("rg10") { engine, root ->
        val identity = ready(engine, "rg10"); repeat(9) { commitRv(engine, "rg10", identity) }
        failure("RV_STAGE_INCOMPLETE") { engine.startNextInvariant("rg10", identity) }
        assertEquals(10, engine.read("rg10").getInt("next_rv")); root.deleteRecursively()
    }

    @Test fun rg11_TEN_OF_TEN_SURROGATE_COMMITS_COMPLETE_ONLY_RV_STAGE() = withEngine("rg11") { engine, root ->
        val identity = ready(engine, "rg11"); repeat(10) { commitRv(engine, "rg11", identity) }
        engine.startNextInvariant("rg11", identity)
        assertEquals("STARTED", engine.read("rg11").getJSONArray("invariants").getJSONObject(0).getString("state"))
        failure("DUAL_TERMINAL_GATE_INCOMPLETE") { engine.terminalize("rg11", identity) }
        root.deleteRecursively()
    }

    @Test fun rg12_SURROGATE_RV_STAGE_DOES_NOT_BYPASS_NINE_INVARIANT_TERMINAL_GATE() = withEngine("rg12") { engine, root ->
        val identity = ready(engine, "rg12"); repeat(10) { commitRv(engine, "rg12", identity) }; repeat(8) { commitInvariant(engine, "rg12", identity) }
        failure("DUAL_TERMINAL_GATE_INCOMPLETE") { engine.terminalize("rg12", identity) }
        assertEquals(9, engine.read("rg12").getInt("next_invariant")); root.deleteRecursively()
    }

    private fun ready(engine: V7DurableOrchestrator, id: String): V7DurableOrchestrator.Identity {
        val identity = identity(V7RvRegistryCatalog.adminPass10Binding())
        engine.create(id, V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize(id, identity)
        return identity
    }
    private fun commitRv(engine: V7DurableOrchestrator, id: String, identity: V7DurableOrchestrator.Identity) {
        engine.startNextRv(id, identity); engine.completeRv(id, identity, V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, evidence("rv"), "surrogate")); engine.commitRv(id, identity); engine.advanceCommittedRv(id, identity)
    }
    private fun commitInvariant(engine: V7DurableOrchestrator, id: String, identity: V7DurableOrchestrator.Identity) {
        engine.startNextInvariant(id, identity); engine.commitInvariant(id, identity, V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, evidence("invariant"), "surrogate")); engine.advanceCommittedInvariant(id, identity)
    }
    private fun identity(binding: V7RvRegistryBinding): V7DurableOrchestrator.Identity { val digest = "A".repeat(64); return V7DurableOrchestrator.Identity(digest, binding.contentSha256, digest, digest, digest, digest, digest) }
    private fun evidence(label: String) = label.padEnd(64, '0').take(64)
    private fun failure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private fun withEngine(id: String, block: (V7DurableOrchestrator, File) -> Unit) { val root = Files.createTempDirectory("v7-$id").toFile(); block(V7DurableOrchestrator(root), root) }
}
