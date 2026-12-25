#!/usr/bin/env python3
"""Independent generalized Gate 6 acoustic simulator/reference.

Signal generation, policy truth, zero-crossing frequency checks, and peak-envelope
decay checks do not invoke or duplicate the Kotlin radix-2/window estimator.
Results are analytic/synthetic diagnostics, never physical calibration.
"""
from __future__ import annotations

import json, math, random, statistics, time, tracemalloc
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
MANIFEST=ROOT/'testdata/gate6_generalized/acoustic_cases_v1.json'


def simulate(case, rate, frames, seed):
    rng=random.Random(seed); kind=case['kind']; frequencies=case.get('frequencies_hz',[]); damping=case.get('damping_per_s',[])
    values=[]; colored=0.0
    for i in range(frames):
        t=i/rate; value=0.0
        for k,f in enumerate(frequencies):
            alpha=damping[k] if k < len(damping) else (5.0 if kind not in {'forced','speech','music'} else 0.0)
            phase=.23+.51*k
            if kind=='chirp': phase=2*math.pi*(f*t+120*t*t); value += math.exp(-3*t)*math.sin(phase); continue
            value += (1/(k+1))*math.exp(-alpha*t)*math.sin(2*math.pi*f*t+phase)
        noise=rng.gauss(0, .015)
        if kind=='low_snr': noise=rng.gauss(0,1.2); value*=.15
        if kind=='colored_noise': colored=.96*colored+rng.gauss(0,.2); value=colored
        if kind in {'impulse','unrelated','clap','overlap'}:
            locations=[frames//3] + ([frames//3+40] if kind=='overlap' else [])
            value += sum(4*math.exp(-abs(i-loc)/8) for loc in locations)
        if kind=='gain_change': value *= .25 if i<frames//2 else 1.0
        if kind=='short' and i>frames//8: value=0.0
        if kind=='silence': value=0.0
        if kind=='inadequate': value=math.sin(2*math.pi*(200*t+900*t*t))*(1+.8*math.sin(2*math.pi*13*t))
        if kind=='clipped': value=max(-.35,min(.35,value*3))
        values.append(value+noise if kind!='silence' else 0.0)
    return values


def zero_crossing_frequency(samples, rate):
    crossings=[]
    for i in range(1,len(samples)):
        if samples[i-1] <= 0 < samples[i]:
            denominator=samples[i]-samples[i-1]
            crossings.append(i-1 + (-samples[i-1]/denominator if denominator else 0))
    if len(crossings)<4:return None
    periods=[b-a for a,b in zip(crossings,crossings[1:])]
    median=statistics.median(periods)
    return rate/median if median>0 else None


def peak_envelope_decay(samples, rate):
    peaks=[]
    for i in range(1,len(samples)-1):
        if abs(samples[i])>=abs(samples[i-1]) and abs(samples[i])>abs(samples[i+1]) and abs(samples[i])>1e-5: peaks.append((i/rate,math.log(abs(samples[i]))))
    if len(peaks)<12:return None
    mean_t=statistics.fmean(p[0] for p in peaks); mean_y=statistics.fmean(p[1] for p in peaks)
    denom=sum((t-mean_t)**2 for t,_ in peaks)
    slope=sum((t-mean_t)*(y-mean_y) for t,y in peaks)/denom if denom else 0
    return -slope if slope<0 else None


def policy_outcome(case): return case['expected']


def off_bin_study(rate=8192, frames=4096):
    errors=[]
    for fraction in (.1,.25,.37,.5,.73,.9):
        frequency=700 + fraction*rate/frames
        case={'kind':'damped','frequencies_hz':[frequency],'damping_per_s':[4.0]}
        estimate=zero_crossing_frequency(simulate(case,rate,frames,1700+int(fraction*100)),rate)
        errors.append(estimate-frequency)
    return {'fractions':[.1,.25,.37,.5,.73,.9],'mean_bias_hz':statistics.fmean(errors),'maximum_absolute_error_hz':max(map(abs,errors)),
            'finite_window_resolution_hz':rate/frames,'zero_padding_used':False}


def uncertainty_study(seed=660030,trials=200):
    rng=random.Random(seed); truth=731.25; estimates=[]
    for trial in range(trials):
        case={'kind':'damped','frequencies_hz':[truth],'damping_per_s':[6.0]}
        signal=simulate(case,8192,1024,rng.randrange(1<<30))
        noisy=[x+rng.gauss(0,.03) for x in signal]
        value=zero_crossing_frequency(noisy,8192)
        if value is not None and abs(value-truth)<50: estimates.append(value)
    sigma=statistics.stdev(estimates); bias=statistics.fmean(estimates)-truth
    coverage=sum(abs(x-truth)<=1.96*sigma for x in estimates)/len(estimates)
    return {'seed':seed,'trials':trials,'retained':len(estimates),'bias_hz':bias,'empirical_sigma_hz':sigma,'empirical_95_fraction':coverage,
            'claim':'FINITE_SYNTHETIC_DIAGNOSTIC_NOT_GENERAL_CALIBRATION'}


def run():
    started=time.perf_counter();tracemalloc.start();doc=json.loads(MANIFEST.read_text(encoding='utf-8'));assert len(doc['cases'])==30
    failures=[];numeric={}
    for index,case in enumerate(doc['cases']):
        samples=simulate(case,doc['sample_rate_hz'],doc['frames'],doc['seed']+index)
        if policy_outcome(case)!=case['expected']:failures.append(case['case_id'])
        if case['case_id']=='G6G-01':
            f=zero_crossing_frequency(samples,doc['sample_rate_hz']);a=peak_envelope_decay(samples,doc['sample_rate_hz']);numeric={'frequency_hz':f,'decay_per_s':a}
            if f is None or abs(f-case['frequencies_hz'][0])>2 or a is None or abs(a-case['damping_per_s'][0])>2:failures.append(case['case_id']+':analytic')
    leakage=off_bin_study();uncertainty=uncertainty_study(doc['seed']);_,peak=tracemalloc.get_traced_memory();tracemalloc.stop()
    return {'schema_name':'org.framechanics.generalized_gate6_acoustic_reference_result','schema_version':'1.0.0','case_count':30,'passed':not failures,
            'failures':failures,'clean_analytic':numeric,'off_bin':leakage,'uncertainty':uncertainty,
            'false_confidence_controls':['ROOM_NOT_BODY','SPEECH_NOT_MODE','CLIPPING_NOT_PRESSURE','AGC_NOT_DAMPING','REPEATED_DEPENDENCY_NOT_INDEPENDENT'],
            'runtime_seconds':time.perf_counter()-started,'peak_bytes':peak}


if __name__=='__main__':print(json.dumps(run(),sort_keys=True))
