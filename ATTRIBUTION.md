# Contributions, tools and external material

## Project origin and contributions

I originated Framechanics after learning about characteristic atomic frequencies in physics class. My first question was whether frequency information could determine an object's **absolute mass**. In subsequent research I recognized that atomic transition frequencies and mechanical resonance describe different mechanisms, and that an ideal mechanical resonance frequency depends on effective stiffness and mass together. I reformulated the project as an audiovisual inverse-mechanics investigation: what can a phone recording support, and when is a physical quantity unidentifiable?

I researched the underlying mechanisms, directed the scientific and functional requirements, examined results, tested the application on physical devices, and directed subsequent revisions. Early on, withheld measurements frustrated me. The investigation made me more interested in separating **insufficient physical evidence** from **an inadequate algorithm**. The retained bottle-tracking failure and controlled acoustic-timing result are examples of why that distinction matters.

**ChatGPT and Codex substantially assisted scientific investigation, mathematical formulation, architecture, implementation, debugging, validation, documentation and presentation.** The repository does not claim I manually authored every line of code. Historical Git commit metadata identifies changes and dates, not individual human or AI authorship. The project requirements and scientific objections are recorded in retained directives; exact line-by-line authorship is not independently established by the selected archive.

The original [A/B/C/D synthetic kit](testdata/synthetic_abcd/KIT_PROVENANCE.md) states that its videos, generator and verification material were created with ChatGPT assistance. This repository labels them as constructed inputs. The bottle audit is based on a real indoor recording and retained manual visible-object annotations; the precise authorship of those annotations cannot be independently determined from the selected artifacts. [Evidence origins and hashes](evidence/ORIGINS.json) document selected copies.

The diagrams and charts under [visuals/](visuals/) were generated during **publication preparation** with [render_figures.py](tools/render_figures.py) from retained numerical evidence. Decoded A/D stills came from included synthetic MP4s. Nokia app screenshots and the P26 diagnostic contact sheet are copies of original retained images, not redrawn interfaces.

## Production and verification dependencies

The Android project declares [AGP 8.13.0 and Kotlin Android plugin 2.2.21](android/build.gradle.kts), uses Gradle 8.13 through its [wrapper](android/gradle/wrapper/gradle-wrapper.properties), and calls Android framework media, camera, sensor and local-storage APIs. The [app build file](android/app/build.gradle.kts) declares JUnit 4.13.2 and JSON-java `20250517` for host tests, and AndroidX Test JUnit 1.2.1 / Runner 1.6.2 for instrumentation. These libraries are **dependencies**, not code copied into this repository. The optional independent audio verifier uses NumPy and PyAV/FFmpeg; no wheels or FFmpeg binaries are bundled.

| Project or component | Role | License information source |
| --- | --- | --- |
| [Kotlin](https://github.com/JetBrains/kotlin/blob/v2.2.21/license/LICENSE.txt), [Android framework/AndroidX Test](https://github.com/android/android-test/blob/main/LICENSE) | Android language, framework and test libraries | Official project notices; check exact distributed binary notices when releasing artifacts. |
| [Gradle](https://docs.gradle.org/current/userguide/licenses.html) | Build tool, not bundled as a full distribution here | Official Gradle license page. The wrapper JAR and launcher are retained for build reproducibility. |
| [JUnit 4](https://github.com/junit-team/junit4/blob/main/LICENSE-junit.txt), [JSON-java](https://github.com/stleary/JSON-java/blob/master/LICENSE) | Host tests | Upstream license files. |
| [NumPy](https://numpy.org/doc/stable/license.html), [PyAV](https://github.com/PyAV-Org/PyAV/blob/master/pyproject.toml), [FFmpeg](https://ffmpeg.org/legal.html) | Optional reference verification | Upstream project notices; FFmpeg binary licensing depends on build configuration. No binaries redistributed here. |

DAVIS 2017 and MobileSAM appear in historical research notes, but their datasets, model weights and code are **not** included and are not RC9 production dependencies. Historical scientific specifications contain research directions that exceed the verified app.

Physics references in [scientific foundations](docs/SCIENTIFIC_FOUNDATIONS.md) were consulted while preparing this publication copy. Their presence is not a claim that those exact sources drove the original development.

## Licensing boundary

The project owner has approved public sharing of the included source, documentation, evidence, synthetic media and diagnostic images. **No additional open-source license is granted for Framechanics by this repository.** Public accessibility does not by itself grant reuse rights. The repository contains no signing keys, credentials, original private recordings or release APK. Dependency and asset notes here are provenance information, not an exhaustive legal determination.
