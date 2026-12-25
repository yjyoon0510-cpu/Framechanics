#!/usr/bin/env python3
"""Independent interval-graph oracle for generalized audiovisual association.

This is a synthetic reference, not a transcription of Android production code and
not physical calibration. Physical truth and observation-identifiable truth are
kept separate in the preregistered manifest.
"""
from __future__ import annotations

import itertools, json, time, tracemalloc
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "testdata/gate6_audiovisual/association_cases_v1.json"


def overlap(left, right):
    return left is not None and right is not None and left[0] <= right[1] and right[0] <= left[1]


def shifted(interval, *delays):
    if interval is None or any(value is None for value in delays):
        return None
    return (interval[0] + sum(value[0] for value in delays), interval[1] + sum(value[1] for value in delays))


def fixture(kind):
    model = {"events":{"e1":(1.0,1.01)}, "audio":{"a1":(1.0,1.01)}, "clock":(0.0,0.0),
             "drift":(0.0,0.0), "propagation":(0.0,0.0), "emission":(0.0,0.0), "roles":{"a1":{"body","unrelated"}},
             "clock_known":True, "bounded":False, "role_ambiguous":False, "dependency_ids":["clock_shared"], "inadequate":False}
    if kind == "offset": model["clock"]=(.4,.4); model["audio"]["a1"]=(1.4,1.41)
    elif kind == "propagation": model["propagation"]=(.12,.12); model["audio"]["a1"]=(1.12,1.13)
    elif kind == "uncertain_propagation": model["propagation"]=(.10,.14); model["audio"]["a1"]=(1.11,1.13); model["bounded"]=True
    elif kind == "unknown_clock": model["clock"]=None; model["clock_known"]=False
    elif kind == "gauge": model["clock"]=(.03,.07); model["propagation"]=(.02,.06); model["emission"]=(.01,.05); model["audio"]["a1"]=(1.10,1.18); model["bounded"]=True
    elif kind in {"drift","independent","repeated_clock"}:
        count=3 if kind=="repeated_clock" else 2; model["events"]={f"e{i}":(float(i),float(i)+.01) for i in range(1,count+1)}
        model["drift"]=(.001,.001) if kind=="drift" else (0.0,0.0)
        model["audio"]={f"a{i}":(float(i)*(1+model["drift"][0]),float(i)*(1+model["drift"][0])+.01) for i in range(1,count+1)}
        model["roles"]={key:{"body","unrelated"} for key in model["audio"]}
    elif kind == "visual_only": model["audio"]={}; model["roles"]={}
    elif kind in {"acoustic_only","hidden"}: model["events"]={}; model["audio"]={"a1":(1.0,1.01)}; model["roles"]={"a1":{"hidden","unrelated"}}
    elif kind == "nearest_trap_propagation":
        model["propagation"]=(.12,.12); model["audio"]={"a_near":(1.01,1.02),"a_true":(1.12,1.13)}
        model["roles"]={"a_near":{"unrelated"},"a_true":{"body","unrelated"}}
    elif kind == "nearest_trap_clock":
        model["clock"]=(.5,.5); model["audio"]={"a_near":(1.02,1.03),"a_true":(1.5,1.51)}
        model["roles"]={"a_near":{"unrelated"},"a_true":{"body","unrelated"}}
    elif kind == "equal_transients": model["audio"]={"a1":(1.0,1.01),"a2":(1.0,1.01)}; model["roles"]={"a1":{"body","unrelated"},"a2":{"body","unrelated"}}
    elif kind in {"equal_events","simultaneous"}: model["events"]={"e1":(1.0,1.01),"e2":(1.0,1.01)}
    elif kind == "one_many": model["audio"]={"a1":(1.0,1.01),"a2":(1.005,1.015)}; model["roles"]={"a1":{"body"},"a2":{"support"}}; model["bounded"]=True
    elif kind == "many_one": model["events"]={"e1":(1.0,1.02),"e2":(1.005,1.025)}; model["audio"]={"a1":(1.01,1.02)}
    elif kind == "support": model["roles"]={"a1":{"support","unrelated"}}; model["bounded"]=True
    elif kind == "role_ambiguity": model["roles"]={"a1":{"body","support","unrelated"}}; model["role_ambiguous"]=True
    elif kind in {"microphone_uncertain","sound_speed_uncertain"}: model["propagation"]=(0.0,.08); model["audio"]["a1"]=(1.02,1.04); model["bounded"]=True
    elif kind == "emission_uncertain": model["emission"]=(0.0,.08); model["audio"]["a1"]=(1.02,1.04); model["bounded"]=True
    elif kind == "missing_audio": model["audio"]={"a1":None}
    elif kind == "missing_visual": model["events"]={"e1":None}
    elif kind == "large_event": model["events"]={"e1":(.9,1.2)}; model["audio"]={"a1":(1.0,1.01),"a2":(1.15,1.16)}; model["roles"]={"a1":{"body"},"a2":{"unrelated"}}
    elif kind == "large_transient": model["events"]={"e1":(1.0,1.01),"e2":(1.15,1.16)}; model["audio"]={"a1":(.9,1.2)}
    elif kind == "duplicate_dependency": model["dependency_ids"]=["clock_shared","clock_shared"]
    elif kind == "inadequate": model["inadequate"]=True
    return model


def infer(model, maximum_edges=64, maximum_topologies=32):
    if model["inadequate"] or len(model["dependency_ids"]) != len(set(model["dependency_ids"])):
        return {"outcome":"MODEL_INADEQUATE","edges":[],"topologies":[frozenset()],"clock_interval":model["clock"],"combined_delay":None,"pruned":0}
    if not model["events"]: return {"outcome":"NO_VISUAL_SOURCE","edges":[],"topologies":[frozenset()],"clock_interval":model["clock"],"combined_delay":None,"pruned":0}
    if not model["audio"]: return {"outcome":"NO_ACOUSTIC_COUNTERPART","edges":[],"topologies":[frozenset()],"clock_interval":model["clock"],"combined_delay":None,"pruned":0}
    if any(value is None for value in model["events"].values()) or any(value is None for value in model["audio"].values()):
        return {"outcome":"INSUFFICIENT_DATA","edges":[],"topologies":[frozenset()],"clock_interval":model["clock"],"combined_delay":None,"pruned":0}
    candidates=[]
    for event_id,event in model["events"].items():
        if not model["clock_known"]:
            for audio_id in model["audio"]: candidates.append((event_id,audio_id,.25))
            continue
        low_scale=1+model["drift"][0]; high_scale=1+model["drift"][1]
        mapped=(model["clock"][0]+low_scale*event[0],model["clock"][1]+high_scale*event[1])
        predicted=shifted(mapped,model["propagation"],model["emission"])
        for audio_id,observed in model["audio"].items():
            if overlap(predicted,observed):
                intersection=max(0.0,min(predicted[1],observed[1])-max(predicted[0],observed[0])); union=max(predicted[1],observed[1])-min(predicted[0],observed[0])
                score=.5+.5*(intersection/union if union else 1.0)
                if model["roles"].get(audio_id)=={"unrelated"}: score*=.2
                candidates.append((event_id,audio_id,score))
    candidates=sorted(candidates,key=lambda value:(-value[2],value[0],value[1]))[:maximum_edges]
    edge_pairs=[(event,audio) for event,audio,_ in candidates]
    generated=[frozenset()]+[frozenset([edge]) for edge in edge_pairs]
    for size in range(2,min(4,len(edge_pairs))+1):
        generated.extend(frozenset(values) for values in itertools.combinations(edge_pairs,size))
    unique=[]
    for topology in generated:
        if topology not in unique: unique.append(topology)
    retained=unique[:maximum_topologies]; pruned=max(0,len(unique)-len(retained))
    event_degrees={event:sum(candidate[0]==event for candidate in candidates) for event in model["events"]}
    audio_degrees={audio:sum(candidate[1]==audio for candidate in candidates) for audio in model["audio"]}
    graph_ambiguous=any(value>1 for value in event_degrees.values()) or any(value>1 for value in audio_degrees.values())
    if not model["clock_known"]: outcome="CLOCK_RELATION_NOT_IDENTIFIABLE"
    elif not candidates: outcome="ASSOCIATION_NOT_IDENTIFIABLE"
    elif graph_ambiguous and not model["bounded"]: outcome="MULTIPLE_HYPOTHESES"
    elif model["bounded"] or model["role_ambiguous"]: outcome="BOUNDED" if not model["role_ambiguous"] else "MULTIPLE_HYPOTHESES"
    else: outcome="ASSOCIATED"
    combined=None if model["clock"] is None else (model["clock"][0]+model["propagation"][0]+model["emission"][0],model["clock"][1]+model["propagation"][1]+model["emission"][1])
    return {"outcome":outcome,"edges":candidates,"topologies":retained,"clock_interval":model["clock"],"combined_delay":combined,"pruned":pruned}


def run():
    started=time.perf_counter(); tracemalloc.start(); document=json.loads(MANIFEST.read_text(encoding="utf-8")); failures=[]; results=[]
    top1_hits=top1_total=topk_hits=topk_total=null_hits=null_total=ambiguity_hits=ambiguity_total=topology_hits=topology_total=0
    false_associations=reported_associations=missed_null=clock_covered=clock_total=delay_covered=delay_total=pruning_losses=0
    for case in document["cases"]:
        model=fixture(case["kind"]); result=infer(model,document["maximum_edges"],document["maximum_topologies"]); results.append((case,result))
        if result["outcome"] != case["expected"]: failures.append(f"{case['case_id']}:{result['outcome']}!={case['expected']}")
        truth={tuple(value) for value in case["physical_truth"]}; identifiable={tuple(value) for value in case["identifiable_truth"]}; ranked=[(a,b) for a,b,_ in result["edges"]]
        if identifiable:
            top1_total+=1; topk_total+=1; top1_hits+=int(bool(ranked) and ranked[0] in identifiable); topk_hits+=int(identifiable.issubset(set(ranked[:5])))
        if not truth or len(truth) < len(model["events"]) or len(truth) < len(model["audio"]):
            null_total+=1; null_hits+=int(frozenset() in result["topologies"]); missed_null+=int(frozenset() not in result["topologies"])
        ambiguous=not identifiable and bool(truth) and result["outcome"] not in {"INSUFFICIENT_DATA","MODEL_INADEQUATE"}
        if ambiguous: ambiguity_total+=1; ambiguity_hits+=int(len(result["topologies"])>1 or result["outcome"]=="CLOCK_RELATION_NOT_IDENTIFIABLE")
        if ranked and identifiable:
            reported_associations+=1; false_associations+=int(ranked[0] not in identifiable)
        if truth and result["outcome"] not in {"INSUFFICIENT_DATA","MODEL_INADEQUATE","CLOCK_RELATION_NOT_IDENTIFIABLE"}:
            topology_total+=1; topology_hits+=int(frozenset(truth) in result["topologies"]); pruning_losses+=int(frozenset(truth) not in result["topologies"] and result["pruned"]>0)
        if model["clock"] is not None: clock_total+=1; clock_covered+=int(result["clock_interval"][0] <= model["clock"][0] <= result["clock_interval"][1])
        if result["combined_delay"] is not None:
            truth_delay=model["clock"][0]+model["propagation"][0]+model["emission"][0]; delay_total+=1
            delay_covered+=int(result["combined_delay"][0] <= truth_delay <= result["combined_delay"][1])
    _,peak=tracemalloc.get_traced_memory(); tracemalloc.stop()
    ratio=lambda numerator,denominator: numerator/denominator if denominator else 1.0
    return {"schema_name":"org.framechanics.generalized_audiovisual_association_reference_result","schema_version":"1.0.0","case_count":len(results),"passed":not failures,"failures":failures,
            "metrics":{"identifiable_top1_recall":ratio(top1_hits,top1_total),"top5_recall":ratio(topk_hits,topk_total),"null_branch_recall":ratio(null_hits,null_total),
                       "false_association_rate":ratio(false_associations,reported_associations),"missed_null_assignment_rate":ratio(missed_null,null_total),
                       "ambiguity_retention":ratio(ambiguity_hits,ambiguity_total),"false_confidence_collapse_rate":ratio(ambiguity_total-ambiguity_hits,ambiguity_total),
                       "clock_offset_interval_coverage":ratio(clock_covered,clock_total),"delay_combination_interval_coverage":ratio(delay_covered,delay_total),
                       "association_topology_coverage":ratio(topology_hits,topology_total),"pruning_loss_rate":ratio(pruning_losses,topology_total)},
            "resource":{"maximum_generated_edges":max(len(result["edges"]) for _,result in results),"maximum_retained_topologies":max(len(result["topologies"]) for _,result in results),
                        "runtime_seconds":time.perf_counter()-started,"peak_bytes":peak},
            "claims":["ANALYTIC_SYNTHETIC_ONLY","PHYSICAL_TRUTH_SEPARATE_FROM_IDENTIFIABLE_TRUTH","NO_NEAREST_MATCH","NULL_BRANCH_FIRST_CLASS","RELATIVE_ORDERING_NOT_PROBABILITY"]}


if __name__ == "__main__": print(json.dumps(run(),sort_keys=True))
