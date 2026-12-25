# RC2 Nokia device decision

RC2 (`0.9.0-release-candidate.2`, code 35) was installed in place on Nokia C300
`[device serial redacted]` with its original matching test APK. Both exact authorized hashes,
package identities, version, and shared signer were verified before installation.
No app data was cleared or application package uninstalled. A recoverable
pre-update copy and the P30/P36 rollback APKs remain available. The 1,199
pre-RC2 files, including the earlier 1,072, were hash-identical after testing.

The RC1 near-black false visual-motion finding is resolved for the exposed
recording: a copy replay and a fresh dark capture both withheld visual
trajectories and pixel velocity. Bright tests retained legitimate anonymous
image motion, including 12/12 eligible regions in the preserved camera replay.
Illuminated fixture import exposed numerical pixel velocities and uncertainty
intervals in Results, and persisted History restored after process restart.
These are functional and observation-admission checks. The fixture is not
independent physical accuracy evidence, and anonymous feature motion is not
confirmed body motion.

The first campaign passed the dark replay 1/1, exposed media regressions 12/12,
and raw/capture/lifecycle checks 13/14. The sole failure was a test assertion
requiring nonzero samples for an explicitly absent gyroscope. After separate
authorization, the corrected test-only APK was installed in place. The
gyroscope regression passed, and the entire selected device suite passed
again: 14/14 raw/capture/lifecycle and 13/13 dark/exposed media tests. All
1,199 pre-RC2 files remained hash-identical after the rerun. The production
app APK stayed at the exact authorized RC2 hash and version code 35, and no
new app fatal exception or ANR appeared. The **RC2 functional device-validation
milestone is closed**; this does not validate physical accuracy.

The RC1 229-second dark run was a costly full-clip visual fallback, not an
observed hang: it processed up to 360 high-resolution decoded frames. RC2's
low-light gate avoids that work for admitted near-black scenes. The bright
preserved replay still took 156.3 seconds for 162 frames, comparable with
RC1's 158.1 seconds, so practical analysis latency remains poor. The highest
sampled PSS was 129,851 KiB after import; sampling does not establish a peak.

**Decision: RC2 is not ready for final release.** Bright-scene latency needs an
evidence-preserving improvement or an explicit operating limit, and actual
moving-body numerical accuracy
needs controlled real recordings with independent trajectory/scale ground
truth. No current result validates absolute mass or general contact physics.
See `validation/release/rc2_device_result.json` and `docs/VALIDATION.md`.
