package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DM01-DM04 validate only the contract-preserving D fixture binding migration. */
class V7CanonicalDFixtureBindingMigrationTest {
    @Test fun dm01_MIGRATED_D_FIXTURE_RESOLVES_APPROVED_ADMIN_SURROGATE_REGISTRY() {
        assertEquals(V7RvRegistryCatalog.adminPass10Binding().contentSha256, V7CanonicalDTestFixture.identity().rvRegistry)
    }

    @Test fun dm02_MIGRATED_D_FIXTURE_DURABLE_CREATE_SUCCEEDS() = withEngine("dm02") { engine, root ->
        val identity = V7CanonicalDTestFixture.identity(); engine.create("dm02", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        assertEquals("READY", engine.read("dm02").getString("lifecycle")); assertEquals("ARV01", engine.read("dm02").getJSONArray("rv").getJSONObject(0).getString("id")); root.deleteRecursively()
    }

    @Test fun dm03_LEGACY_A_DIGEST_REMAINS_REJECTED_AS_UNKNOWN_REGISTRY() = withEngine("dm03") { engine, root ->
        failure("RV_REGISTRY_BINDING_UNKNOWN") { engine.create("dm03", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, V7CanonicalDTestFixture.legacyRegistryIdentity()) }
        root.deleteRecursively()
    }

    @Test fun dm04_MIGRATION_DOES_NOT_CHANGE_D02_CANONICAL_ASSERTION_PATH() = withEngine("dm04") { engine, root ->
        val identity = V7CanonicalDTestFixture.identity(); engine.create("dm04", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        val state = File(engine.runDirectory("dm04"), "run_state.json"); val malformed = "{".toByteArray(); state.writeBytes(malformed)
        File(engine.runDirectory("dm04"), "run_state.sha256").writeText(engine.sha256(malformed))
        failure("MALFORMED_RUN_STATE") { engine.read("dm04") }; root.deleteRecursively()
    }

    private fun failure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private fun withEngine(id: String, block: (V7DurableOrchestrator, File) -> Unit) { val root = Files.createTempDirectory("v7-$id").toFile(); block(V7DurableOrchestrator(root), root) }
}
