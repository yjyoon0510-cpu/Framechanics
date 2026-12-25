package org.framechanics.app.result

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V7DurableOrchestratorTest {
    private fun engine()=V7DurableOrchestrator(Files.createTempDirectory("v7-journal").toFile())
    private fun ids()=V7DurableOrchestrator.Identity("A".repeat(64),"A".repeat(64),"A".repeat(64),"A".repeat(64),"A".repeat(64),"A".repeat(64),"A".repeat(64))
    private fun evidence(label:String)=V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64,'0').take(64),"surrogate")
    @Test fun `X01 create ready has zero exposure and no started work`(){val e=engine();val q=e.create("run",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,ids());assertEquals("READY",q.getString("lifecycle"));assertEquals(0,q.getInt("administrative_exposure"));assertEquals("NOT_STARTED",q.getJSONArray("rv").getJSONObject(0).getString("state"))}
    @Test fun `X04 dispatch before exposure is rejected`(){val e=engine();e.create("run",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,ids());try{e.startNextRv("run",ids());throw AssertionError("dispatch accepted")}catch(x:V7DurableOrchestrator.Failure){assertEquals("NO_DURABLE_EXPOSURE",x.code)}}
    @Test fun `D04 started rv replays on same run recovery`(){val e=engine();e.create("run",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,ids());e.authorize("run",ids());e.startNextRv("run",ids());val q=e.recover("run",ids());assertEquals(1,q.getInt("replay_count"));assertEquals("NOT_STARTED",q.getJSONArray("rv").getJSONObject(0).getString("state"))}
    @Test fun `Y08 terminalization rejects incomplete invariant stage`(){val e=engine();e.create("run",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,ids());e.authorize("run",ids());repeat(10){e.startNextRv("run",ids());e.completeRv("run",ids(),evidence("rv$it"));e.commitRv("run",ids());e.advanceCommittedRv("run",ids())};repeat(8){e.startNextInvariant("run",ids());e.commitInvariant("run",ids(),evidence("i$it"));e.advanceCommittedInvariant("run",ids())};try{e.terminalize("run",ids());throw AssertionError("terminal accepted")}catch(x:V7DurableOrchestrator.Failure){assertEquals("DUAL_TERMINAL_GATE_INCOMPLETE",x.code)}}
    @Test fun `Y09 dual terminal gate accepts ten rv and nine invariant commits`(){val e=engine();e.create("run",V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,ids());e.authorize("run",ids());repeat(10){e.startNextRv("run",ids());e.completeRv("run",ids(),evidence("rv$it"));e.commitRv("run",ids());e.advanceCommittedRv("run",ids())};repeat(9){e.startNextInvariant("run",ids());e.commitInvariant("run",ids(),evidence("i$it"));e.advanceCommittedInvariant("run",ids())};val q=e.terminalize("run",ids());assertEquals("TERMINAL",q.getString("lifecycle"));assertTrue(q.getString("terminal_report_sha256").length==64)}
}
