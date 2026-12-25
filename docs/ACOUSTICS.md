# Acoustic inverse physics

## Scientific role

### Gate 6 concrete boundary

The generalized local profile models recorded PCM as a mixture of latent excitation, body/support response, propagation, room response, microphone/device transfer, Android processing, unrelated sources, and noise. Version `1.1.0` streams bounded multi-scale Hann windows through a radix-2 FFT for spectral proposals and performs a separate bounded raw-energy scan for transient support. Spectral proposal sampling must never make unvisited intervals appear transient-free: the transient scan uses contiguous minimum windows whenever its declared raw-frame budget covers the admitted PCM, and otherwise reports `RESOURCE_LIMITED` / incomplete transient coverage. It records exact retained transient windows and transformations, and produces transient intervals, unassigned spectral components, conditional component-specific damping/Q, component-count alternatives, and provisional repeated modal-candidate fingerprints. Digital amplitude remains sample code; finite support bounds frequency precision; clipping/gain/AGC, short support, close mixtures, inconsistent repeated decay, and model inadequacy withhold affected damping/Q claims.

Every component retains body/support/room/device/speech/music/unrelated/mixture/unresolved source alternatives. Repetition shares dependencies and is not evidence of independence, body identity, contact, material, or mass. The audiovisual handoff exposes acoustic timing/support only, with no event selection. A strict pre-evidence boundary still refuses association without typed cross-clock and propagation evidence; admitted evidence now feeds the bounded association mixture described below. Neither path performs nearest-event matching. The local-acoustic and additive audiovisual specifications are `docs/GATE6_VALIDATION_SPEC.md` and `docs/GATE6_AUDIOVISUAL_VALIDATION_SPEC.md`; P6 still defers physical validation.

Audio is a physical observation channel with its own clocks, propagation, transfer functions, saturation, and mixtures. It can help localize event time, identify repeatable resonant components, associate events across observations, and constrain mechanical parameter combinations. It does not, by itself, turn a sound into a collision, material label, or mass.

### Bounded decoded-PCM timing

For container audio, each decoded PCM buffer is anchored by its decoder presentation timestamp:
`t(i) = t_buffer_pts + i / sample_rate`. Buffer offsets, frame counts, channel interleaving,
format changes, and PTS discontinuities are preserved as decode evidence. A transient first has a
coarse bounded-window center and may receive a sample-local derivative onset only inside that
same observed window. Its reported interval includes the coarse/refined disagreement and sample
quantization; no fixed AAC/codec, microphone, or video offset is applied without container or
calibration evidence. Resource pruning preserves temporally diverse source-unresolved candidates
before audio-visual association rather than selecting only globally loud candidates.

## Observation and generative mixture

A conceptual channel signal is

```text
y_c(t) = Encode/AGC/Compress_c(
           h_mic,c * [sum_s h_path,c,s * x_s](t)
         ) + electronic_noise_c(t),
```

where sources `s` can include:

- short contact excitation;
- modes of every participating or nearby body;
- support/table/floor structural vibration;
- room reflections and reverberant decay;
- speech, music, footsteps, claps, doors, and unrelated events;
- device handling and microphone/case vibration.

The microphone response `h_mic`, acoustic/structural path `h_path`, nonlinear/time-varying automatic gain control, codec, and clipping may be unknown. Convolution and nonlinear processing mean an observed peak or decay is not a direct source waveform.

For a candidate approximately linear ringdown over a valid interval,

```text
x_s(t) = sum_k A_ske exp[-d_sk (t - tau_s)]
                    cos(2 pi f_sk (t - tau_s) + phi_ske)
         + residual_s(t),   t >= tau_s.
```

`f_sk` is modal frequency in Hz, `d_sk` damping rate in `s^-1`, and `Q_sk` is approximately `pi f_sk / d_sk` under the stated lightly damped convention. Amplitude `A_ske` and phase `phi_ske` are event/channel/path dependent. Modes may be coupled, nonlinear, time-varying, unresolved, or outside microphone bandwidth; the ringdown is a candidate model, not a universal truth.

## Pipeline as physical inference

1. Preserve original packets/waveform, channel layout, timestamps, codec/AGC metadata, and clipping/drop indicators.
2. Estimate clock mapping and retain uncertainty; do not align modalities solely by nearest peak/frame.
3. Propose transient/time-frequency components robust to speech/music/noise, including a no-contact/unknown-source hypothesis.
4. Fit competing local models: impulsive ringdown mixture, continuing tonal source, speech/noise, support/room-dominated decay, overlapping events, and artifact.
5. Associate candidate excitation and components with visual event/participant/geometry hypotheses, retaining alternatives.
6. Across repeated events, infer a hierarchical body fingerprint: stable mode distributions plus event-specific excitation amplitude/phase and contact-location/path effects.
7. Run posterior predictive/residual checks and, where measurable, audio-visual modal comparisons.
8. Report observed components, conditional physical parameters, or refusal with contamination and bandwidth reasons.

Denoising/source-separation/ML outputs are derived observations or priors. They retain method/version and calibration; their confidence is not a physical posterior, and inference must be tested for separation artifacts and deleted modes.

## Excitation, bodies, support, and room

Contact excites modes according to force-time profile, contact position/direction, boundary conditions, and bodies/supports involved. Consequently:

- absence of a mode in one impact does not prove absence from a body;
- amplitude is generally not persistent identity evidence without path/excitation calibration;
- mode frequency/damping stability across varied impacts is stronger identity evidence than one waveform;
- support and room components can also repeat, so repetition alone does not assign a mode to a body;
- multiple participants can contribute overlapping modes to the same event;
- body removal/motion, changed support, multiple microphone channels, or visible vibration can help distinguish sources when available.

A `BodyAcousticFingerprint` is a probability distribution over persistent component parameters, observability/detection rates, and association hypotheses. It references all contributing events. It is not a fixed embedding or semantic label. Event amplitudes, phases, contact position/direction, and path/room response remain event/channel nuisance variables.

## Environmental contamination

Speech, music, environmental activity, and reverberation are normal operating conditions. The model uses robust/mixture likelihoods, time-frequency continuity, repeated-event evidence, visual timing, and residual checks. It must retain `unknown/unrelated source` and `audio false positive` alternatives. If contamination overlaps the needed time-frequency region or source separation is not validated, the correct output is `INSUFFICIENT_DATA` for affected acoustic parameters.

Clipping destroys amplitude/shape information; AGC and compression can alter decay estimates; codec windows smear transients; noise suppression/beamforming may be device-specific and nonlinear; reverberation adds decays and comb structure; microphone/case bandwidth suppresses low/high modes. Frequency may remain more robust than amplitude in some conditions, but this must be calibrated rather than assumed.

## Propagation and synchronization

For acoustic path `p`,

```text
t_audio,p = t_contact + distance_p / c_sound + clock_offset(t) + path/device_latency_p.
```

Distance, path, sound speed, clock offset/drift, buffer latency, and onset fit are uncertain. Reflections introduce multiple delayed paths. Visual evidence observes an exposure/readout interval, not an instantaneous time. Fusion therefore estimates a contact-time distribution jointly or compares candidate alignments; audio does not blindly replace visual timing.

The additive exact timing-gauge reference isolates the algebraic ambiguity
in `t_mic,i=t_contact,i+delta_clock+tau_prop,i` on one fixed event/audio
association topology. One microphone arrival alone identifies none of
the three terms separately. A calibrated visual contact time fixes that
event time but leaves clock offset and unknown propagation confounded;
a known propagation delay alone leaves contact time and clock offset
confounded. At least one event with both independent visual timing and
propagation calibration can identify the shared offset under this model.
Repeated events with unknown event-specific delays do not do so. This
reference reports exact nullspace status only, with no contact time,
clock estimate, association choice, or physical validation claim.

For an affine clock, the separate structural reference uses
`t_mic,i = a*t_visual,i + b + tau_prop,i` with independently timed
visual contacts. One independently calibrated travel delay identifies
only the clock map at that event time, not rate `a` and offset `b`
separately. Two calibrated delays at distinct visual times identify both
under the selected affine/path/association model; same-time events or
arbitrarily many unknown event-specific delays do not. Exact rank says
nothing about the practical precision of nearly coincident calibration
times. No numeric clock fit, uncertainty, source assignment, or physical
validation is supplied by this reference.

A separate conditional generalized least-squares clock reference accepts
effective arrivals after independently calibrated propagation delays
have been subtracted. Its supplied full covariance must include audio,
path-delay, and their cross terms. Cholesky whitening and time centering
estimate affine rate and the clock value at an observed visual reference
time, with their joint covariance. Close calibration times enlarge rate
variance. Weighted residual is retained but does not by itself validate
the affine clock or chosen acoustic paths. Visual timing is treated as
exact only within this reference; real exposure/readout and clock
uncertainty require a broader model.

The joint audio/path handoff can derive that effective covariance from
the ordered joint covariance of microphone arrivals and calibrated
delays. It applies `Cov(audio-delay) = Cov(audio)+Cov(delay)
- Cov(audio,delay)-Cov(delay,audio)`, including cross-event entries.
Positive semidefiniteness is checked on the declared joint matrix;
singularity is allowed there if the difference has a positive-definite
covariance for the GLS fit. Neither a calibrated delay mean nor its
covariance can be supplied by an unmeasured path without changing the
scientific claim.

Visual contact times also have uncertainty from exposure/readout, frame
time, and event localization. A local affine residual-covariance audit
accepts the full joint covariance of visual event times and effective
audio arrivals at a declared clock rate `a`, then computes
`Cov(delta_audio-a*delta_visual)` with all cross terms. It returns no
clock fit: inserting this rate-dependent covariance into exact-time GLS
would not resolve errors-in-variables bias or event-time alternatives.

For just two calibrated events, uncertain visual and effective-audio
gaps form a ratio problem. A known-covariance joint-Gaussian reference
inverts the test of `mu_audio_gap = a*mu_visual_gap`. If the visual gap
is weak relative to its uncertainty, the rate confidence set can split
into two unbounded branches or cover all real rates; a finite point
estimate and local standard error would conceal that ambiguity. The
reference reports the unconstrained algebraic set and does not select a
physical positive-rate branch or validate the chosen acoustic paths.
The two-event joint-time handoff derives visual and effective-audio gap
covariance from all four event-time estimates before the ratio test.
Shared timing errors can cancel in the gaps; cross-modal and cross-event
terms are retained. A path delay still has to be independently calibrated
before an arrival can enter as an effective audio time.

When distance/c_sound is negligible relative to total calibrated timing uncertainty for a stated purpose, an approximation may omit it with a sensitivity bound in provenance. It is never silently assumed zero.

## Audio-visual modal cross-checking

If image data resolve periodic deformation/texture motion above the measured spatial/temporal noise floor, a visual vibration-frequency observation can be compared with acoustic components only after a comparable clock and overlapping PTS support interval are established. Agreement must account for aliasing, rolling shutter, exposure integration, camera motion, mode-shape visibility, audio clock mapping, and multiple comparisons. Frequency and time compatibility remain hypotheses, not source assignment.

Matching independently observed frequency distributions increases evidence for a shared physical mode/source. It does not independently identify mass, stiffness, or material. If visual resolution cannot detect the predicted amplitude/frequency, the absence of detection is censored evidence—not zero vibration.

## Consumer-phone limits

- Unknown microphone frequency/phase response and case coupling limit calibrated amplitude/phase.
- AGC, limiter, noise suppression, beamforming, and codec may be undocumented or metadata-poor.
- One/few microphones make arbitrary source separation underdetermined.
- Sample clocks and camera clocks may have offset/drift/latency.
- Low-frequency structural modes or ultrasonic modes may lie outside usable bandwidth.
- Short contact/ringdown duration limits frequency and damping resolution.
- Reverberation and supports can dominate body radiation.
- Audio propagation geometry is usually incompletely observed.

Therefore acoustic outputs often remain component-level, source-ambiguous, or model-dependent. Device calibration can improve claims but must be versioned and propagated.

## Ambition classification

| Ambition | Scientific assessment | Conditions/limits |
|---|---|---|
| Preserve waveform/timing and detect clipping/drop/contamination | Well-grounded | Requires verified capture semantics; detection itself has uncertainty. |
| Propose candidate transient intervals robustly | Well-grounded as observation extraction | Not equivalent to contact; benchmark false alarms under speech/music/noise. |
| Estimate resolved damped sinusoid frequencies from clean ringdowns | Well-grounded within model | Resolution, overlap, time variation, and transfer response must be diagnosed. |
| Estimate damping/Q | Plausible but difficult | Highly sensitive to room/support decay, AGC, window length, and mode overlap. |
| Refine an acoustic fingerprint across repeated impacts | Plausible but difficult | Requires hierarchical event/path/contact-location model and identity uncertainty. |
| Associate modes with a visible body | Research-grade/experimental | Needs geometry/repetition/intervention or visible vibration; support/body ambiguity often remains. |
| Separate overlapping body/support/room sources from a single phone | Research-grade/experimental | Often underdetermined; ML separation is auxiliary and device/domain dependent. |
| Infer continuous elastic/material parameters | Research-grade/experimental | Requires geometry, boundary conditions, mode family, transfer model, and independent constraints. |
| Infer authoritative absolute mass from ordinary sound alone | Fundamentally non-identifiable in general | Frequencies constrain stiffness-to-mass/density combinations; amplitude adds unknown excitation/path/mic gains. Extra calibrated constraints are required. |
| Semantic material label from a spectrogram | Auxiliary at most | A classifier can provide a prior/interpretation, not substitute for physical parameters. |

## Uncertainty and identifiability

Joint uncertainty among frequency, damping, amplitude, onset, source count, and source association must be retained. Short windows produce correlated frequency/damping estimates. Unknown source count creates multimodality; a covariance around one fit is inadequate. Use profile likelihood, bootstrap, posterior samples, or competing mixture models as validated.

Typical non-identifiabilities include exchanging body and support modes, trading source spectrum with microphone/room response, trading stiffness and mass/density in eigenfrequencies, and trading excitation magnitude with radiation/path gain. Report identifiable modal frequencies or ratios/combinations even when physical attribution is not identifiable.

## Research required before implementation

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which modal estimators and model-order criteria are reliable for short, overlapping, nonstationary, reverberant phone recordings? | FFT peaks and single-order fits can split/merge modes and understate uncertainty. | Primary signal-processing/system-identification papers and controlled simulation. | G6 estimator family and uncertainty method. |
| How do target Android devices apply AGC, limiting, noise suppression, beamforming, and codec processing under candidate capture APIs? | These operations can invalidate damping/amplitude models. | Official device/API documentation plus calibrated recording experiments. | Capture mode, device envelope, amplitude/damping claim policy. |
| What interventions or repeated-event designs distinguish body modes from supports and room response using one phone? | Source association is central and often underdetermined. | Primary structural acoustics/source-separation research and controlled experiments. | G6 fingerprint/source-association model. |
| When does audio-visual vibration matching exceed aliasing, rolling-shutter, and multiple-testing limits? | False matches would overstate body association. | Primary vibration measurement literature and synchronized high-speed ground truth. | G6 visual-modal cross-check gate. |
| Which acoustic parameter combinations contribute independent absolute-mass information after conditioning on geometry, boundary, and material uncertainty? | Prevents mass-from-sound overclaiming. | Primary modal inverse-problem literature and structural identifiability analysis. | G8 acoustic mass likelihood. |

## Generalized audiovisual association boundary

The dedicated audiovisual layer admits typed cross-clock plus propagation/emission evidence and constructs a bounded event/transient topology mixture. It retains null/unrelated branches, multiple clock maps, delay gauges, source alternatives, and relative scores; it performs no nearest-event matching and no body-mode assignment. Its additive frozen software specification is `docs/GATE6_AUDIOVISUAL_VALIDATION_SPEC.md`; P6 still defers physical validation.

Event-to-transient compatibility is not component-to-body attribution. The strict modal handoff carries candidate events, transient edges, component candidates, participants, source/support alternatives, timing, dependencies, and lineage while explicitly leaving component/body assignment absent.

## Generalized modal/vibration continuation

The modal layer re-reads the exact integrity-verified acoustic root at its audiovisual handoff so frequency intervals, damping adequacy, component-count alternatives, source alternatives, and processing diagnostics are not lost through the timing-association view. This is an additive contract repair; it does not change acoustic analysis or audiovisual edge ranking.

Visual/acoustic frequency interval overlap, admitted aliases, harmonics, and coincidence remain different hypotheses. Support, room/device, hidden, coupled body-support, unresolved, and no-structural-mode branches survive even when event timing is compatible. Finite exposure uses its integration transfer operator, and the absence of resolved visual motion is censored rather than treated as zero vibration. Damping remains component/model evidence and is never relabeled intrinsic material damping.

## Modal parameter and mass-constraint boundary

The implementation uses the linear structural model \(M\\ddot q + C\\dot q + Kq = F\) only as a declared model family.  Its undamped modes satisfy \((K - \\omega^2 M)\\phi = 0\); in the one-mode special case, \(f=(2\\pi)^{-1}\\sqrt{k/m_\\mathrm{eff}}\).  Thus a measured frequency supports a stiffness-to-effective-inertia combination, not an object mass.  A valid modal-mass constraint requires a compatible structural family, boundary condition, mode assignment, response adequacy, and independent information that fixes the otherwise common stiffness/inertia scale.  An input/output frequency-response measurement can supply more information only when its forcing and response calibration are themselves represented; phone audio alone is not such a force measurement.

This boundary follows established experimental-modal practice: frequency-response functions are used to estimate modal parameters, while operational-only modal analysis lacks the mass-normalized information needed to synthesize an FRF ([NIST modal-estimation overview](https://www.nist.gov/publications/frequency-domain-modal-estimation-techniques-experimental-techniques); [combined experimental/operational modal analysis](https://www.sciencedirect.com/science/article/pii/S0022460X16000924)).  The finite-element/modal formulation likewise derives frequencies and shapes jointly from mass and stiffness matrices rather than treating frequency as a direct mass sensor ([NASA structural modal analysis](https://ntrs.nasa.gov/api/citations/19710016228/downloads/19710016228.pdf)).

Accordingly, the production handoff may retain `GENERALIZED_STIFFNESS`, `GENERALIZED_INERTIA`, modal-frequency, damping, and mode-shape constraints with shared dependency lineage.  It must withhold whole-body mass unless a separate admissible forward-model equivalence and independent scale-setting factor enter the same connected hypothesis.  Reusing the same resonance to first infer stiffness and then infer mass is circular and remains rejected.  This is analytic/synthetic software scope only; controlled calibration and independent physical validation remain required for any real modal-mass claim.

The additive exact structural reference makes this gauge explicit for a
selected small-vibration family with a fixed modal coordinate convention:
`omega_i^2 = k_i/(alpha_i m_body)`. Here `alpha_i` is the mode-specific
effective-inertia participation fraction, not a value supplied by hearing
or detecting a resonance. Each observed frequency supplies only one
log-linear combination of body mass, modal stiffness, and participation.
Adding more modes with their own unknown `k_i` and `alpha_i` leaves the
body-mass scale free. Independent stiffness and participation calibration
for the same mode removes that target gauge under the selected family;
calibrating stiffness for one mode and participation for another does not.
For any finite set of observed modes in this independent-mode family,
mass is structurally identifiable exactly when at least one mode has
both factors calibrated. The three-mode finite subset validation
enumerates every such calibration pattern under the declared model.
The necessity follows by setting a nonzero perturbation
`delta log m=1`: for each mode with free stiffness set
`delta log k_i=1, delta log alpha_i=0`; when stiffness is fixed,
participation must be free and can take `delta log alpha_i=-1`.
Every frequency row stays unchanged. If one mode has both factors
fixed, its row instead forces `delta log m=0`, proving sufficiency.
The reference retains exact rational null directions alongside float
display copies; the former certify the integer log-sensitivity rows.
It reports exact row/null-space status and never outputs a mass
number, practical interval, mode attribution, or physical validation claim.

In the stronger shared-stiffness family
`omega_i^2=c_i k0/(alpha_i m_body)`, known mode coefficients `c_i`
link all frequencies to one unknown `k0`. Even if every `alpha_i` is
independently known, the common transformation of `k0` and `m_body`
preserves all frequencies. Calibrated `k0` alone still trades body mass
against unknown participation. Calibrated `k0` plus one independent
`alpha_i` removes the mass gauge; with all included modes observed, their
remaining participations are then structurally determined in this exact
family. The reference checks this rank result only. It cannot establish
that unknown objects obey the shared-stiffness family or that any
participation calibration is physically available.
For this shared-stiffness family, mass is structurally identifiable
exactly when the shared stiffness and at least one participation are
calibrated; every three-mode participation subset is checked.
If shared stiffness is free, perturb both `log m` and `log k0` by one.
If stiffness is fixed but every participation is free, perturb
`log m` by one and every `log alpha_i` by minus one. Both leave all
frequency rows unchanged. A fixed shared stiffness and one fixed
participation force the mass perturbation to zero.

The conditional modal-mass support reference applies the declared
small-vibration relation `omega_i^2=k_i/(alpha_i*m_body)` only when a
mode's positive angular-frequency-squared, generalized stiffness, and
whole-body participation-factor supports are all supplied under one
fixed coordinate convention. Its mode-specific mass interval is
`[k_lo/(alpha_hi*omega2_hi), k_hi/(alpha_lo*omega2_lo)]`; every admitted
mode shares one body mass, so incompatible intervals reject the
selected model family. Missing stiffness or participation calibration
does not turn frequency into a mass measurement. A declared complete
joint rectangle makes the intersection a conditional exact support;
otherwise it is an outer bound. The reference takes `omega^2` support
as input to avoid treating a decimal approximation of `pi` as exact
calibration. Neither resonance amplitude nor a semantic material
prior supplies `alpha` or `k`, and no real calibration is claimed.
The reference now requires separate explicit declarations that each
stiffness interval and participation interval was calibrated
independently of the modal frequency being inverted. Numeric ranges
without these declarations are retained as inputs but never admitted
as mass constraints. A declaration still needs provenance and
independent real-world calibration before any experimental mass
claim; it is not verified merely because a boolean was supplied.
A mode also requires an explicit declaration that it belongs to the
anonymous body being constrained. A frequency attributable to a
support, room, coupled structure or device response cannot be used
as that body's modal mass equation. An unattributed mode is retained
with a named refusal. This declaration is only a selected
source-association hypothesis and does not replace audiovisual
ownership evidence or competing attribution models.
The finite modal-alternatives reference compares different body,
support and selected calibration assignments over the same declared
frequency supports. It keeps every branch, including an unattributed
support-mode branch that leaves body mass unconstrained. A body-mass
singleton survives only if every nonconflicting declared branch has
complete joint support for that same value. Different exact values
remain model-dependent; interval or outer branches prevent a precise
cross-branch claim. No branch probability or exhaustive source model
is implied.
