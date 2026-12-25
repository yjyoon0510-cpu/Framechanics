package org.framechanics.app.result

import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CP01--CP08: the final create path's shared, side-effect-free preparation. */
class V7CreationPreflightTest {
    @Test fun cp01_REAL_CREATION_PREFLIGHT_IS_NON_PERSISTING() {
        val root = Files.createTempDirectory("v7-cp01-").toFile(); val engine = V7DurableOrchestrator(root)
        val prepared = engine.prepareCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, realIdentity())
        assertFalse(prepared.directory.exists()); assertTrue(root.list()?.isEmpty() == true)
    }
    @Test fun cp02_REAL_CREATION_PREFLIGHT_PRODUCES_READY_EXPOSURE_ZERO_NO_RV_STATE() {
        val state = engine("cp02").prepareCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, realIdentity()).initialState
        assertEquals("READY", state.getString("lifecycle")); assertEquals(0, state.getInt("scientific_exposure")); assertEquals(0, state.getInt("administrative_exposure")); assertEquals(1, state.getInt("next_rv")); assertEquals(1, state.getInt("next_invariant")); assertEquals(0, started(state,"rv")); assertEquals(0, committed(state,"rv")); assertEquals(0, started(state,"invariants")); assertEquals(0, committed(state,"invariants")); assertTrue(state.isNull("terminal_report_sha256"))
    }
    @Test fun cp03_REAL_PREFLIGHT_REQUIRES_FROZEN_PRODUCTION_REGISTRY() = failure("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY") { engine("cp03").prepareCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, adminIdentity()) }
    @Test fun cp04_ADMIN_PREFLIGHT_REQUIRES_APPROVED_SURROGATE_REGISTRY() = failure("ADMIN_RUN_REQUIRES_APPROVED_SURROGATE_RV_REGISTRY") { engine("cp04").prepareCreate("admin", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, realIdentity()) }
    @Test fun cp05_CREATE_DELEGATES_TO_SAME_PREFLIGHT_IMPLEMENTATION() {
        val engine = engine("cp05"); val identity = adminIdentity(); val prepared = engine.prepareCreate("admin", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        assertFalse(prepared.directory.exists()); val created = engine.create("admin", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        assertEquals(prepared.initialState.toString(), created.toString())
    }
    @Test fun cp06_ADMIN_PREFLIGHT_STATE_EQUALS_ADMIN_CREATE_INITIAL_PERSISTED_STATE() {
        val engine = engine("cp06"); val identity = adminIdentity(); val expected = engine.prepareCreate("admin", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity).initialState
        val persisted = engine.create("admin", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); assertEquals(expected.toString(), persisted.toString()); assertEquals(expected.toString(), engine.read("admin").toString())
    }
    @Test fun cp07_REAL_PREFLIGHT_DOES_NOT_INCREMENT_REAL_RUN_COUNT() {
        val root = Files.createTempDirectory("v7-cp07-").toFile(); val engine = V7DurableOrchestrator(root); val before = root.listFiles()?.count { it.isDirectory } ?: 0
        engine.prepareCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, realIdentity()); val after = root.listFiles()?.count { it.isDirectory } ?: 0; assertEquals(0,before); assertEquals(0,after)
    }
    @Test fun cp08_REAL_PREFLIGHT_DOES_NOT_CREATE_FILES_OR_CALLBACKS() {
        val root = Files.createTempDirectory("v7-cp08-").toFile(); val engine = V7DurableOrchestrator(root); engine.prepareCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, realIdentity())
        assertTrue(root.list()?.isEmpty() == true); assertTrue(engine.auditTrail().isEmpty())
    }
    private fun engine(id:String) = V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile())
    private fun realIdentity() = identity(V7RvRegistryCatalog.productionBinding().contentSha256)
    private fun adminIdentity() = identity(V7RvRegistryCatalog.adminPass10Binding().contentSha256)
    private fun identity(registry:String):V7DurableOrchestrator.Identity { val d="A".repeat(64); return V7DurableOrchestrator.Identity(d,registry,d,d,d,d,d) }
    private fun started(state:JSONObject, section:String) = (0 until state.getJSONArray(section).length()).count { state.getJSONArray(section).getJSONObject(it).getString("state") == "STARTED" }
    private fun committed(state:JSONObject, section:String) = (0 until state.getJSONArray(section).length()).count { state.getJSONArray(section).getJSONObject(it).getString("state").startsWith("COMMITTED") }
    private fun failure(code:String, block:()->Unit) { try { block(); throw AssertionError("expected $code") } catch (e:V7DurableOrchestrator.Failure) { assertEquals(code,e.code) } }
}
