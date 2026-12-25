package org.framechanics.app.result

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Focused registry-relative controls for the E05/E14 assertion reconciliation. */
class V7CanonicalEReconciliationTest {
    @Test fun er01_FROZEN_PRODUCTION_REGISTRY_ORDINAL_ONE_REMAINS_RV01() {
        val entry = V7RvRegistryCatalog.productionBinding().entries.single { it.ordinal == 1 }
        assertEquals("RV01", entry.id)
    }

    @Test fun er02_APPROVED_ADMIN_REGISTRY_ORDINAL_ONE_IS_ARV01() {
        val entry = V7RvRegistryCatalog.adminPass10Binding().entries.single { it.ordinal == 1 }
        assertEquals("ARV01", entry.id)
    }

    @Test fun er03_ADMIN_RECONCILIATION_DOES_NOT_BIND_PRODUCTION_REGISTRY() {
        val admin = V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, V7RvRegistryCatalog.adminPass10Binding().contentSha256)
        assertEquals(V7RvRegistryCatalog.ADMIN_PASS10_ID, admin.id)
        catalogFailure("ADMIN_RUN_REQUIRES_APPROVED_SURROGATE_RV_REGISTRY") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, V7RvRegistryCatalog.productionBinding().contentSha256) }
    }

    @Test fun er04_REAL_RECONCILIATION_DOES_NOT_BIND_ADMIN_REGISTRY() {
        val production = V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, V7RvRegistryCatalog.productionBinding().contentSha256)
        assertEquals(V7RvRegistryCatalog.PRODUCTION_ID, production.id)
        catalogFailure("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, V7RvRegistryCatalog.adminPass10Binding().contentSha256) }
    }

    @Test fun er05_E05_ASSERTION_USES_BOUND_REGISTRY_NEXT_ENTRY_NOT_LITERAL_ID() {
        val engine = engine("er05"); val identity = V7CanonicalERebindFixture.identity(); engine.create("er05", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize("er05", identity)
        val expected = engine.resolvedRvRegistry("er05", identity).entries.single { it.ordinal == 1 }; engine.startNextRv("er05", identity)
        val state = engine.read("er05"); assertEquals(1, state.getInt("next_rv")); assertEquals(expected.id, state.getJSONArray("rv").getJSONObject(0).getString("id")); assertFalse(V7DurableOrchestrator::class.java.methods.single { it.name == "executeNextRv" }.parameterTypes.contains(V7RvEntry::class.java))
    }

    @Test fun er06_E14_REPLAY_ASSERTION_PRESERVES_FULL_BOUND_ENTRY_IDENTITY() {
        val engine = engine("er06"); val identity = V7CanonicalERebindFixture.identity(); engine.create("er06", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize("er06", identity)
        val expected = engine.resolvedRvRegistry("er06", identity).entries.single { it.ordinal == 1 }; engine.startNextRv("er06", identity); val recovered = engine.recover("er06", identity)
        val resolved = engine.resolvedRvRegistry("er06", identity).entries.single { it.ordinal == 1 }; assertEquals(expected, resolved); assertEquals(identity.rvRegistry, recovered.getJSONObject("identity").getString("rv_registry")); assertEquals(expected.id, recovered.getJSONArray("rv").getJSONObject(0).getString("id")); assertEquals("UNCOMMITTED_ITEM_REPLAY", recovered.getJSONArray("rv").getJSONObject(0).getString("diagnostic")); assertEquals("er06", recovered.getString("run_id")); assertEquals(expected.contract, resolved.contract); assertEquals(expected.surface, resolved.surface); assertEquals(expected.entrypoint, resolved.entrypoint)
    }

    private fun engine(id: String) = V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile())
    private fun catalogFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: IllegalArgumentException) { assertEquals(code, error.message) } }
}
