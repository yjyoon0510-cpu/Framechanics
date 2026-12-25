# ADR-G5-001: General impulse constraints with explicit scale gauge

- Status: accepted for software/reference implementation; physical validation deferred
- Date: 2026-08-17

Gate 5 uses contact/impulse candidate constraints rather than experiment-type solvers. The initial implementation consumes explicitly metric, time-resolved synthetic/reference state observations; it refuses raw image-space inputs. It reports only identifiable combinations such as mass ratio or impulse-per-mass, carries external-impulse and joint-contact alternatives, and never sets unobserved rotation to zero. Common scaling of all masses/impulses preserves isolated velocity observations, so absolute mass is explicitly `NOT_IDENTIFIABLE` absent an anchor. Restitution/friction/contact normals are deferred unless the required approach, geometry, rotation, and regime evidence exists.

## Vector/rotation extension â€” 2026-08-17

The software/reference implementation now also accepts explicit three-dimensional metric velocity changes and optional angular-velocity changes. It reports `Δv = J_net/m` as a vector and `Δω = K_net/I` as an angular-impulse-per-inertia combination; neither result supplies mass, inertia, torque, nor a contact decomposition. A scalar mass ratio is emitted only for an externally unforced, two-body, anti-parallel vector exchange within numerical tolerance. Normal restitution is emitted only as `MODEL_DEPENDENT`, and only when a unit contact normal, resolved candidate contact, and independently supported contact-regime/rotational-coupling flag are all present with positive pre-contact approach and post-contact separation speed. Otherwise restitution remains `NOT_IDENTIFIABLE`. This is analytic/reference functionality only; P5 remains mandatory for physical claims.
