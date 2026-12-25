package org.framechanics.app.result

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V7CanonicalYRegressionTest {
    @Test fun y01_INVARIANT_REGISTRY_EXACTLY_NINE(){val e=InvariantExecutionRegistryV7.checked();assertEquals((1..9).map{"I%02d".format(it)},e.map{it.id});assertEquals(9,e.map{it.callbackBindingIdentity}.toSet().size)}
    @Test fun y02_MISSING_INVARIANT_MAPPING_REJECTED(){failure("INVARIANT_REGISTRY_CARDINALITY_NOT_NINE"){InvariantExecutionRegistryV7.checked(InvariantExecutionRegistryV7.entries.dropLast(1))}}
    @Test fun y03_DUPLICATE_INVARIANT_MAPPING_REJECTED(){val q=InvariantExecutionRegistryV7.entries.toMutableList().apply{this[1]=this[0]};failure("INVARIANT_REGISTRY_MISSING_OR_UNKNOWN_ID"){InvariantExecutionRegistryV7.checked(q)}}
    @Test fun y04_ACTUAL_INVARIANT_EVALUATOR_CALLBACK_INVOKED(){val e=InvariantExecutionRegistryV7.checked().first();val r=V7InvariantEvaluatorAdapter().execute(e,"y04",1);assertEquals(V7AdapterOutcome.PASS,r.outcome);assertEquals(1,r.callbackCount);assertEquals(e.id,r.record?.invariantId)}
    @Test fun y05_STATIC_DIGEST_CANNOT_SATISFY_INVARIANT_RESULT(){val e=InvariantExecutionRegistryV7.checked().first();val r=V7InvariantEvaluatorAdapter(emptyList()).execute(e,"A".repeat(64),1);assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR,r.outcome);assertEquals(0,r.callbackCount)}
    @Test fun y06_INVARIANT_FAIL_PERSISTS(){val (o,i)=ready("y06");val e=InvariantExecutionRegistryV7.entries.first();val r=testAdapter(e,V7InvariantStatus.FAIL).execute(e,"y06",1);o.startNextInvariant("y06",i);o.commitInvariant("y06",i, outcome(V7DurableOrchestrator.ItemState.COMMITTED_FAIL,r));assertEquals("COMMITTED_FAIL",o.read("y06").getJSONArray("invariants").getJSONObject(0).getString("state"))}
    @Test fun y07_INVARIANT_INFRASTRUCTURE_ERROR_DISTINCT(){val (o,i)=ready("y07");val e=InvariantExecutionRegistryV7.entries.first();val r=throwingAdapter(e).execute(e,"y07",1);assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR,r.outcome);o.startNextInvariant("y07",i);o.commitInvariant("y07",i,outcome(V7DurableOrchestrator.ItemState.INFRASTRUCTURE_ERROR,r));assertEquals("INFRASTRUCTURE_ERROR",o.read("y07").getJSONArray("invariants").getJSONObject(0).getString("state"))}
    @Test fun y08_TERMINAL_REJECTS_EIGHT_OF_NINE_INVARIANTS(){val(o,i)=ready("y08");repeat(8){o.startNextInvariant("y08",i);o.commitInvariant("y08",i,manual("$it"));o.advanceCommittedInvariant("y08",i)};durable("DUAL_TERMINAL_GATE_INCOMPLETE"){o.terminalize("y08",i)}}
    @Test fun y09_TERMINAL_INVARIANT_GATE_ALLOWS_NINE_OF_NINE(){val(o,i)=ready("y09");repeat(9){o.startNextInvariant("y09",i);o.commitInvariant("y09",i,manual("$it"));o.advanceCommittedInvariant("y09",i)};assertEquals("TERMINAL",o.terminalize("y09",i).getString("lifecycle"))}
    @Test fun y10_FULL_SHADOW_INVARIANT_STAGE_CALLS_AND_COMMITS_ALL_NINE(){val(o,i)=ready("y10");val s=o.evaluateAllInvariants("y10",i);assertEquals(9,s.getInt("surrogate_invariant_callback_count"));assertEquals(9,o.auditTrail().count{it.section=="invariants"&&it.phase=="CALLBACK_RETURN"});assertEquals(9,(0 until 9).count{s.getJSONArray("invariants").getJSONObject(it).getString("state")=="COMMITTED_PASS"})}
    private fun ready(id:String):Pair<V7DurableOrchestrator,V7DurableOrchestrator.Identity>{val d="A".repeat(64);val i=V7DurableOrchestrator.Identity(d,V7RvRegistryCatalog.adminPass10Binding().contentSha256,d,d,d,d,d);val o=V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile());o.create(id,V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN,i);o.authorize(id,i);repeat(10){o.startNextRv(id,i);o.completeRv(id,i,manual("rv$it"));o.commitRv(id,i);o.advanceCommittedRv(id,i)};return o to i}
    private fun manual(x:String)=V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS,x.padEnd(64,'0').take(64),"manual")
    private fun outcome(s:V7DurableOrchestrator.ItemState,r:V7InvariantAdapterResult)=V7DurableOrchestrator.Outcome(s,r.evidenceSha256?:"A".repeat(64),r.diagnostic)
    private fun testAdapter(e:InvariantExecutionRegistryV7.Entry,s:V7InvariantStatus):V7InvariantEvaluatorAdapter{val b=V7InvariantCallbackBindings.bindings.first{it.invariantId==e.id}.copy(callback={V7InvariantRecord(e.id,"org.framechanics.v7.invariant.${e.id}","test",e.contract,"y",s,emptyList(),"controlled","test")});return V7InvariantEvaluatorAdapter(listOf(b))}
    private fun throwingAdapter(e:InvariantExecutionRegistryV7.Entry)=V7InvariantEvaluatorAdapter(listOf(V7InvariantCallbackBindings.bindings.first{it.invariantId==e.id}.copy(callback={throw IllegalStateException("controlled")})))
    private fun failure(c:String,b:()->Unit){try{b();throw AssertionError()}catch(x:IllegalArgumentException){assertEquals(c,x.message)}}
    private fun durable(c:String,b:()->Unit){try{b();throw AssertionError()}catch(x:V7DurableOrchestrator.Failure){assertEquals(c,x.code)}}
}
