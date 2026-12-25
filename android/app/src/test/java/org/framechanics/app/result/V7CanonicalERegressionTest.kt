package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import java.util.Comparator
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** E01-E20 controls exercise the closed final V7 RV registry and dispatch boundary without RV callbacks. */
class V7CanonicalERegressionTest {
    @Test fun e01_REGISTRY_EXACTLY_TEN() {
        val entries = V7RvExecutionRegistry.checked()
        assertEquals((1..10).map { "RV%02d".format(it) }, entries.map { it.id }); assertEquals(10, entries.size)
    }
    @Test fun e02_DUPLICATE_MAPPING_REJECTED() {
        val duplicate = V7RvExecutionRegistry.entries.toMutableList().apply { this[1] = this[0] }
        registryFailure("RV_REGISTRY_ID_DUPLICATE") { V7RvExecutionRegistry.checked(duplicate) }
    }
    @Test fun e03_MISSING_MAPPING_REJECTED() {
        registryFailure("RV_REGISTRY_CARDINALITY_INVALID") { V7RvExecutionRegistry.checked(V7RvExecutionRegistry.entries.dropLast(1)) }
    }
    @Test fun e04_UNKNOWN_RV_ID_REJECTED() {
        registryFailure("RV_ID_UNRESOLVED:RV11") { V7RvExecutionRegistry.resolve("RV11") }
    }
    @Test fun e05_RV_EXECUTION_ORDER_ENFORCED() {
        val e = engine("e05"); authorize(e, "e05"); val registry = e.resolvedRvRegistry("e05", ids()); val expected = registry.entries.single { it.ordinal == 1 }; val future = registry.entries.single { it.ordinal == 2 }
        assertFalse(dispatcherAcceptsCallerSelectedEntry()); assertEquals(1, e.read("e05").getInt("next_rv")); e.startNextRv("e05", ids())
        val state = e.read("e05"); val item = state.getJSONArray("rv").getJSONObject(expected.ordinal - 1); assertEquals(expected.id, item.getString("id")); assertEquals("STARTED", item.getString("state")); assertEquals("NOT_STARTED", state.getJSONArray("rv").getJSONObject(future.ordinal - 1).getString("state")); durableFailure("RV_START_INVALID") { e.startNextRv("e05", ids()) }; assertEquals(1, e.read("e05").getInt("next_rv"))
    }
    @Test fun e06_DISPATCH_BEFORE_DURABLE_SCIENTIFIC_EXPOSURE_REJECTED() {
        val e = engine("e06"); e.create("e06", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, ids()); var callbacks = 0
        durableFailure("NO_DURABLE_EXPOSURE") { e.executeNextRv("e06", ids(), V7RvAdapter { _, _, _ -> callbacks++; error("must not execute") }) }; assertEquals(0, callbacks)
    }
    @Test fun e07_EXPOSURE_NOT_EXACTLY_ONE_REJECTED() {
        val e = engine("e07"); e.create("e07", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, ids()); durableFailure("NO_DURABLE_EXPOSURE") { e.startNextRv("e07", ids()) }
        e.authorize("e07", ids()); durableFailure("EXPOSURE_REQUIRES_READY") { e.authorize("e07", ids()) }
        val invalid = e.read("e07").put("administrative_exposure", 2); durableFailure("EXPOSURE_COUNTER_INVALID") { e.persistAdministrativeState("e07", invalid) }
    }
    @Test fun e08_WRONG_RUN_ID_REJECTED() {
        val e = engine("e08"); authorize(e, "e08"); durableFailure("MISSING_RUN_STATE") { e.recover("wrong_run", ids()) }
    }
    @Test fun e09_WRONG_MANIFEST_IDENTITY_REJECTED() {
        val e = engine("e09"); authorize(e, "e09"); durableFailure("RECOVERY_BINDING_MISMATCH") { e.recover("e09", ids(manifest = "B".repeat(64))) }
    }
    @Test fun e10_WRONG_SOURCE_BINDING_IDENTITY_REJECTED() {
        val e = engine("e10"); authorize(e, "e10"); durableFailure("RECOVERY_BINDING_MISMATCH") { e.recover("e10", ids(binding = "B".repeat(64))) }
    }
    @Test fun e11_ANDROID_PACKAGE_IDENTITY_MISMATCH_REJECTED() {
        val trace = DeviceTrace(); val result = androidExecutor(trace).execute(androidTarget("E11", "F".repeat(64)))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome); assertTrue(result.diagnostic.startsWith("TARGET_APK_IDENTITY_MISMATCH")); assertEquals(0, trace.instrumentations); assertLifecycleFree(trace)
    }
    @Test fun e12_COMMITTED_RV_CANNOT_RERUN() {
        val e = engine("e12"); authorize(e, "e12"); e.startNextRv("e12", ids()); e.completeRv("e12", ids(), outcome("e12")); e.commitRv("e12", ids()); var callbacks = 0
        durableFailure("RV_START_INVALID") { e.executeNextRv("e12", ids(), V7RvAdapter { _, _, _ -> callbacks++; error("must not execute") }) }; assertEquals(0, callbacks)
    }
    @Test fun e13_FUTURE_RV_CANNOT_EXECUTE_EARLY() {
        val e = engine("e13"); authorize(e, "e13"); assertEquals("RV10", V7RvExecutionRegistry.resolve("RV10").id)
        assertFalse(dispatcherAcceptsCallerSelectedEntry()); e.startNextRv("e13", ids()); val state = e.read("e13"); assertEquals("NOT_STARTED", state.getJSONArray("rv").getJSONObject(9).getString("state"))
    }
    @Test fun e14_STARTED_UNCOMMITTED_USES_UNCOMMITTED_ITEM_REPLAY() {
        val e = engine("e14"); authorize(e, "e14"); val bound = e.resolvedRvRegistry("e14", ids()); val expected = bound.entries.single { it.ordinal == 1 }; e.startNextRv("e14", ids()); val started = e.read("e14")
        assertEquals("e14", started.getString("run_id")); assertEquals(V7RvRegistryCatalog.adminPass10Binding().contentSha256, started.getJSONObject("identity").getString("rv_registry")); assertEquals(1, started.getInt("next_rv")); assertEquals(expected.id, started.getJSONArray("rv").getJSONObject(0).getString("id")); assertEquals(expected.contract, e.resolvedRvRegistry("e14", ids()).entries.single { it.ordinal == 1 }.contract); assertEquals(expected.surface, e.resolvedRvRegistry("e14", ids()).entries.single { it.ordinal == 1 }.surface); assertEquals(expected.entrypoint, e.resolvedRvRegistry("e14", ids()).entries.single { it.ordinal == 1 }.entrypoint)
        val recovered = e.recover("e14", ids()); val item = recovered.getJSONArray("rv").getJSONObject(expected.ordinal - 1); assertEquals(expected.id, item.getString("id")); assertEquals("NOT_STARTED", item.getString("state")); assertEquals("UNCOMMITTED_ITEM_REPLAY", item.getString("diagnostic")); assertEquals("e14", recovered.getString("run_id")); assertEquals(V7RvRegistryCatalog.adminPass10Binding().contentSha256, recovered.getJSONObject("identity").getString("rv_registry")); assertEquals(1, recovered.getInt("next_rv"))
    }
    @Test fun e15_ARBITRARY_CLASS_METHOD_INJECTION_REJECTED() {
        val dispatcher = V7DurableOrchestrator::class.java.methods.single { it.name == "executeNextRv" }
        assertFalse(dispatcherAcceptsCallerSelectedEntry()); assertEquals(1, dispatcher.parameterTypes.count { it == String::class.java })
    }
    @Test fun e16_ARBITRARY_SHELL_GRADLE_TEST_SELECTOR_INJECTION_REJECTED() {
        val dispatcher = V7DurableOrchestrator::class.java.methods.single { it.name == "executeNextRv" }
        assertFalse(dispatcher.parameterTypes.contains(V7RvEntry::class.java)); assertEquals(listOf(String::class.java, V7DurableOrchestrator.Identity::class.java, V7RvAdapter::class.java), dispatcher.parameterTypes.toList())
    }
    @Test fun e17_DRY_RUN_PRECHECK_ZERO_SCIENTIFIC_CALLBACKS() {
        val entries = V7RvExecutionRegistry.checked(); assertEquals(entries, entries.map { V7RvExecutionRegistry.resolve(it.id) }); assertEquals(10, entries.size)
    }
    @Test fun e18_ALL_ANDROID_TARGETS_EXACT_COMPILED() {
        val compiled = androidCompiledMethods(); val android = V7RvExecutionRegistry.checked().filter { it.surface == V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION }
        assertEquals(3, android.size); android.forEach { assertCompiled(compiled, it) }
    }
    @Test fun e19_ALL_JVM_TARGETS_EXACT_COMPILED() {
        val jvm = V7RvExecutionRegistry.checked().filter { it.surface == V7ExecutionSurface.JVM }; assertEquals(7, jvm.size)
        jvm.forEach { entry -> val parts = entry.entrypoint.split("#", limit = 2); assertTrue(Class.forName(parts[0]).declaredMethods.any { it.name == parts[1] }) }
    }
    @Test fun e20_ALL_TEN_CONTRACT_IDENTITIES_UNIQUE_AND_RESOLVABLE() {
        val entries = V7RvExecutionRegistry.checked(); assertEquals(10, entries.map { it.id }.distinct().size); assertEquals(10, entries.map { it.contract }.distinct().size); assertEquals(10, entries.map { it.entrypoint }.distinct().size); assertEquals(entries, entries.map { V7RvExecutionRegistry.resolve(it.id) })
    }

    private fun engine(id: String) = V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile())
    private fun authorize(e: V7DurableOrchestrator, id: String) { e.create(id, V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, ids()); e.authorize(id, ids()) }
    private fun ids(manifest: String = "A".repeat(64), binding: String = "A".repeat(64)) = V7CanonicalERebindFixture.identity(manifest, binding)
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), "E_ADMIN_SURROGATE")
    private fun registryFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: IllegalArgumentException) { assertEquals(code, error.message) } }
    private fun durableFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private fun dispatcherAcceptsCallerSelectedEntry() = V7DurableOrchestrator::class.java.methods.filter { it.name == "executeNextRv" }.any { method -> method.parameterTypes.contains(V7RvEntry::class.java) }
    private fun androidExecutor(trace: DeviceTrace) = V7AndroidDirectInstrumentationExecutor(V7AndroidProcessRunner { arguments -> val result = adb(*arguments.toTypedArray()); trace.commands += arguments; if (arguments.take(3) == listOf("shell", "am", "instrument")) trace.instrumentations++; V7ProcessResult(result.exit, result.output) }, devices = { deviceList() })
    private fun androidTarget(id: String, app: String) = V7AndroidTarget(id, appPackage, testPackage, instrumentation, "org.framechanics.app.result.V7AdminAndroidTargets", "passTarget", app, testSha, "e11_admin", 1, "V7_E_ADMIN")
    private fun adb(vararg arguments: String): Command { val p = ProcessBuilder(*(listOf(adbPath, "-s", serial) + arguments).toTypedArray()).redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; return Command(p.waitFor(), output) }
    private fun deviceList(): List<String> { val p = ProcessBuilder(adbPath, "devices").redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; p.waitFor(); return output.lineSequence().map { it.trim() }.filter { it.matches(Regex("emulator-[0-9]+\\s+device")) }.map { it.substringBefore(' ') }.toList() }
    private fun assertLifecycleFree(trace: DeviceTrace) { assertTrue(trace.commands.none { it.contains("install") || it.contains("uninstall") || it.contains("clear") || it.contains("connectedAndroidTest") }); assertEquals(V7AndroidDirectInstrumentationExecutor.Counters(), androidExecutor(DeviceTrace()).counters()) }
    private fun assertCompiled(compiled: Map<String, Set<String>>, entry: V7RvEntry) { val parts = entry.entrypoint.split("#", limit = 2); assertTrue("missing compiled class ${parts[0]}", compiled.containsKey(parts[0])); assertTrue("missing compiled method ${entry.entrypoint}", compiled.getValue(parts[0]).contains(parts[1])) }
    private fun androidCompiledMethods(): Map<String, Set<String>> {
        val apk = File(requireNotNull(System.getenv("V7_TEST_APK"))); val dexdump = requireNotNull(System.getenv("V7_DEXDUMP")); require(apk.isFile) { "TEST_APK_UNAVAILABLE" }
        val root = Files.createTempDirectory("v7-e-dex-"); val result = linkedMapOf<String, MutableSet<String>>()
        try {
            ZipFile(apk).use { zip -> val entries = zip.entries(); while (entries.hasMoreElements()) { val entry = entries.nextElement(); if (entry.name.matches(Regex("classes(\\d+)?\\.dex"))) zip.getInputStream(entry).use { input -> Files.copy(input, root.resolve(entry.name)) } } }
            Files.list(root).use { files -> files.forEach { dex -> val p = ProcessBuilder(dexdump, "-d", dex.toString()).redirectErrorStream(true).start(); val text = p.inputStream.bufferedReader().use { it.readText() }; require(p.waitFor() == 0) { "DEXDUMP_FAILED" }; var current: String? = null; text.lineSequence().forEach { line -> Regex("Class descriptor\\s+: 'L(.+);'").find(line)?.let { current = it.groupValues[1].replace('/', '.') }; Regex("name\\s+: '(.+)'$").find(line)?.let { match -> current?.let { result.getOrPut(it) { linkedSetOf() }.add(match.groupValues[1]) } } } } }
            return result
        } finally {
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
    private data class Command(val exit: Int, val output: String)
    private class DeviceTrace { val commands = mutableListOf<List<String>>(); var instrumentations = 0 }
    private val adbPath get() = requireNotNull(System.getenv("V7_ADB"))
    private val serial get() = requireNotNull(System.getenv("V7_DEVICE_SERIAL"))
    private val appPackage get() = requireNotNull(System.getenv("V7_TARGET_APP_PACKAGE"))
    private val testPackage get() = requireNotNull(System.getenv("V7_TEST_PACKAGE"))
    private val instrumentation get() = requireNotNull(System.getenv("V7_INSTRUMENTATION_COMPONENT"))
    private val testSha get() = requireNotNull(System.getenv("V7_TEST_APK_SHA256"))
}
