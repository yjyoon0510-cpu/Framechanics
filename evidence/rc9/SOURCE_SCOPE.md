# RC9 publication source scope

The checked-in `android/` tree contains the native production app, Gradle wrapper/configuration, public fixtures and host/device tests that do not require private development recordings. It is a **sanitized source snapshot**, not the original development Git repository. The final publication copy was compared with the verified RC9 source archive (SHA-256 `2BB8FD129A1BD53968A59ACB87DD7C89B6F92668115E51D1D7049FB708DD2B6F`): **all 380 `android/` files were byte-identical**. Publication-facing docs, reference scripts and figures are later additions or edits. The original P34 build manifest identified 399 build/source inputs with digest `584DD05965C9FFC21E9027702916D141418944F41072B98C6292D75A42D54066`; the original cleaned source export retained 396 byte-identical inputs and excluded the three private-evidence tests below.

The publication copy intentionally omits:

- `android/app/src/test/java/org/framechanics/app/gate2/Gate2RetainedEvidenceTest.kt`
- `android/app/src/test/java/org/framechanics/app/campaign/HarshSceneDevelopmentCampaignTest.kt`
- `android/app/src/test/java/org/framechanics/app/campaign/HarshSceneDevelopmentCampaignV16Test.kt`

Those tests read private retained evidence that is not redistributed. Their omission is a **scope change**, not a pass or a fix. The complete RC9 JVM suite was not run, and the 66 earlier full-suite failures remain unreconciled.

Machine-local `BUILD_CURRENT.cmd` and `tools/Build-CurrentStandalone.ps1`, private source history, local configuration, signing keys, original physical recordings, device backups, generated outputs and rollback APKs are also excluded. The public build route is the retained `android/gradlew` and `android/gradlew.bat` with JDK 17 and Android SDK 36. The added [bounded CI workflow](../../.github/workflows/ci.yml) has not yet run remotely. No new local Gradle build was attempted for this publication copy because the Windows free-commit-memory gate remained below its safe threshold.

The original Nokia-verified RC9 signed APK is separately retained with SHA-256 `FDDAAB9BAC23E154799DA04E1E90406F3C5568BAC1DAA0421ACDC7A447E6D03D`, version code 42. It is **not** bundled here. A future debug build from this snapshot will have a different signing identity and is not the historical device-verified APK.
