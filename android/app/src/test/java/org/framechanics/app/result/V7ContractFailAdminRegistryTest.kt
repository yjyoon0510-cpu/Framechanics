package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CF01--CF14 validate the closed ADMIN negative-executor binding. */
class V7ContractFailAdminRegistryTest {
    @Test fun cf01_CONTRACT_FAIL_ADMIN_REGISTRY_IS_CLOSED_AND_VERSIONED() { assertEquals("V7_ADMIN_SURROGATE_CONTRACT_FAIL10_V1", fail.id); assertEquals(fail, V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, fail.contentSha256)) }
    @Test fun cf02_CONTRACT_FAIL_ADMIN_REGISTRY_HAS_EXACTLY_TEN_UNIQUE_ORDERED_ENTRIES() { assertEquals(10,fail.entries.size); assertEquals((1..10).toList(),fail.entries.map{it.ordinal}); assertEquals(10,fail.entries.map{it.id}.distinct().size); assertEquals(10,fail.entries.map{it.contract}.distinct().size) }
    @Test fun cf03_CONTRACT_FAIL_REGISTRY_ORDINAL_ONE_BINDS_EXISTING_JVM_CONTRACT_FAIL_TARGET() { val e=fail.entries.first(); assertEquals("FRV01",e.id); assertEquals(V7ExecutionSurface.JVM,e.surface); assertEquals("org.framechanics.app.result.V7AdminJvmTargets#contractFailTarget",e.entrypoint) }
    @Test fun cf04_PASS10_REGISTRY_REMAINS_BYTE_IDENTICAL() { assertEquals("003837357C8C21C5CB9ABD24A07DF49164AB3665B56E6FF63B445F718214E861",V7RvRegistryCatalog.adminPass10Binding().contentSha256) }
    @Test fun cf05_PRODUCTION_REGISTRY_REMAINS_BYTE_IDENTICAL() { assertEquals("95063BD5E9D06ACE33900F3A27BE1BB7CA3BA0D3BEBE32B8981B5BF00A83381C",V7RvRegistryCatalog.productionBinding().contentSha256) }
    @Test fun cf06_ADMIN_PASS10_REGISTRY_ADMISSIBLE() { assertEquals(V7RvRegistryCatalog.adminPass10Binding(),V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,V7RvRegistryCatalog.adminPass10Binding().contentSha256)) }
    @Test fun cf07_ADMIN_CONTRACT_FAIL_REGISTRY_ADMISSIBLE() { assertEquals(fail,V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,fail.contentSha256)) }
    @Test fun cf08_ADMIN_PRODUCTION_REGISTRY_REJECTED() = catalogFailure("ADMIN_RUN_REQUIRES_APPROVED_SURROGATE_RV_REGISTRY") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,V7RvRegistryCatalog.productionBinding().contentSha256) }
    @Test fun cf09_REAL_PRODUCTION_REGISTRY_ADMISSIBLE() { assertEquals(V7RvRegistryCatalog.productionBinding(),V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN,V7RvRegistryCatalog.productionBinding().contentSha256)) }
    @Test fun cf10_REAL_PASS10_REGISTRY_REJECTED() = catalogFailure("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN,V7RvRegistryCatalog.adminPass10Binding().contentSha256) }
    @Test fun cf11_REAL_CONTRACT_FAIL_REGISTRY_REJECTED() = catalogFailure("REAL_RUN_REQUIRES_FROZEN_PRODUCTION_RV_REGISTRY") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN,fail.contentSha256) }
    @Test fun cf12_UNKNOWN_ADMIN_REGISTRY_REJECTED() = catalogFailure("RV_REGISTRY_BINDING_UNKNOWN") { V7RvRegistryCatalog.resolve(V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,"A".repeat(64)) }
    @Test fun cf13_CONTRACT_FAIL_REGISTRY_FIRST_ENTRY_EXECUTES_ACTUAL_JVM_TARGET_AS_CONTRACT_FAIL() { val r=executeJvm(fail.entries.first(),"cf13",1); assertEquals(V7AdapterOutcome.CONTRACT_FAIL,r.outcome); assertTrue(r.diagnostic.contains("failures=1")) }
    @Test fun cf14_CONTRACT_FAIL_RESULT_PERSISTS_AS_COMMITTED_FAIL_THROUGH_EXECUTE_NEXT_RV() { val e=V7DurableOrchestrator(Files.createTempDirectory("v7-cf14-").toFile()); val i=identity(); e.create("cf14",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,i); e.authorize("cf14",i); val state=e.executeNextRv("cf14",i,V7RvAdapter { entry,run,attempt -> executeJvm(entry,run,attempt) }); assertEquals("COMMITTED_FAIL",state.getJSONArray("rv").getJSONObject(0).getString("state")); assertEquals(2,state.getInt("next_rv")); assertTrue(e.auditTrail().any{it.phase=="COMMITTED_READBACK"}) }
    private val fail get()=V7RvRegistryCatalog.adminContractFail10Binding()
    private fun identity():V7DurableOrchestrator.Identity { val d="A".repeat(64); return V7DurableOrchestrator.Identity(d,fail.contentSha256,d,d,d,d,d) }
    private fun jvm()=V7JvmExactTargetExecutor(androidRoot())
    private fun executeJvm(entry:V7RvEntry,run:String,attempt:Int)=synchronized(jvmLock){jvm().execute(entry,run,attempt)}
    private fun androidRoot():File { val current=File(".").canonicalFile; return when { File(current,"gradlew.bat").isFile->current; current.name=="app" && File(requireNotNull(current.parentFile),"gradlew.bat").isFile->current.parentFile; else->error("ANDROID_GRADLE_ROOT_UNAVAILABLE") } }
    private fun catalogFailure(code:String,block:()->Unit) { try{block();throw AssertionError("expected $code")}catch(e:IllegalArgumentException){assertEquals(code,e.message)} }
    private companion object { val jvmLock=Any() }
}
