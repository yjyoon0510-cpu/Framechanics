package org.framechanics.app.result

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P01-P10: independent canonical probe cases against final V7 capability code. */
class V7CanonicalPRegressionTest {
    @Test fun p01_APP_PRIVATE_PROBE_CREATE_SUCCEEDS() = assertEquals(ok, capability().probeCreate("p01", admin).status)

    @Test fun p02_APP_PRIVATE_PROBE_WRITE_SUCCEEDS() {
        val c = capability(); c.probeCreate("p02", admin)
        assertEquals(ok, c.probeWrite("p02", admin, bytes("deterministic-p02")).status)
    }

    @Test fun p03_APP_PRIVATE_PROBE_EXACT_READBACK_MATCHES() {
        val c = capability(); c.probeCreate("p03", admin)
        val write = c.probeWrite("p03", admin, bytes("deterministic-p03")); val read = c.probeRead("p03", admin)
        assertEquals(ok, read.status); assertEquals(write.payloadSha256, read.payloadSha256)
    }

    @Test fun p04_APP_PRIVATE_PROBE_CONTENT_MISMATCH_DETECTED() {
        val c = capability(); c.probeCreate("p04", admin); c.probeWrite("p04", admin, bytes("actual"))
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_CONTENT_MISMATCH, c.probeCompare("p04", admin, bytes("expected")).status)
    }

    @Test fun p05_MISSING_PROBE_READ_IS_TYPED_FAILURE() = assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_MISSING, capability().probeRead("p05-missing", admin).status)

    @Test fun p06_APP_PRIVATE_PROBE_DELETE_SUCCEEDS() {
        val c = capability(); c.probeCreate("p06", admin); c.probeWrite("p06", admin, bytes("delete"))
        assertEquals(ok, c.probeDelete("p06", admin).status)
    }

    @Test fun p07_APP_PRIVATE_PROBE_DELETE_VERIFIED() {
        val c = capability(); c.probeCreate("p07", admin); c.probeDelete("p07", admin)
        assertEquals(ok, c.probeVerifyDeleted("p07", admin).status)
    }

    @Test fun p08_PROBE_TRANSPORT_FAILURE_DISTINCT_FROM_FILESYSTEM_FAILURE() {
        val root = Files.createTempDirectory("v7-p08-").toFile(); val transport = V7AdministrativeCapabilities.ProbeTransport { _, _ -> throw V7AdministrativeCapabilities.ProbeTransportFailure("controlled") }
        val c = V7AdministrativeCapabilities(V7DurableOrchestrator(root), transport); c.probeCreate("p08", admin)
        val transportFailure = c.probeWrite("p08", admin, bytes("x")).status
        val filesystemFailure = c.probeCreate("p08", admin).status
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_TRANSPORT_ERROR, transportFailure)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_FILESYSTEM_ERROR, filesystemFailure)
        assertNotEquals(transportFailure, filesystemFailure)
    }

    @Test fun p09_ADMIN_PROBE_IS_NEVER_CLASSIFIED_AS_REAL_SCIENTIFIC_RUN() {
        val c = capability(); c.probeCreate("p09", admin)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_REAL_KIND_FORBIDDEN, c.probeRead("p09", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN).status)
    }

    @Test fun p10_REPEATED_PROBE_HAS_NO_STALE_STATE_COLLISION() {
        val c = capability(); repeat(2) { index ->
            assertEquals(ok, c.probeCreate("p10", admin).status); c.probeWrite("p10", admin, bytes("cycle-$index")); c.probeDelete("p10", admin)
            assertEquals(ok, c.probeVerifyDeleted("p10", admin).status)
        }
        assertTrue(c.authoritativeRoot().isDirectory)
    }

    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
    private val ok = V7AdministrativeCapabilities.ProbeStatus.PROBE_OK
    private fun bytes(value: String) = value.toByteArray()
    private fun capability() = V7AdministrativeCapabilities(V7DurableOrchestrator(Files.createTempDirectory("v7-p-").toFile()))
}
