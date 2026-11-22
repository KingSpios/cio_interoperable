# Build environment, gradle, dependencies

<!-- topic `build-env` of cio-index; moved verbatim from the old cio-context skill on 2026-11-17. Keep facts current in the same commit as the code change. -->

- **Canonical project location is `C:\JavaProjects\CIO`, a local NTFS path.** A mirror may exist at a WSL-mounted path (something like `\\wsl.localhost\Ubuntu\...\java\CIO`) — **do not build from there**. Gradle's file hasher throws `java.io.IOException: Incorrect function` on that UNC/network-mounted path (a Windows filesystem-API limitation), confirmed by reproducing it directly. Reads/writes to that path also work but are noticeably slow. If a fresh session's working directory is the WSL path, either `cd` to `C:\JavaProjects\CIO` for build commands or copy the project to a local path first.
- **No system JDK 21 or system Gradle is guaranteed to exist in this dev environment.** What's known to work: `JAVA_HOME=/c/Users/nunes/.jdks/corretto-17.0.5` to run Gradle itself (Gradle 8.12 runs fine on JDK 17); the project's own `java.toolchain.languageVersion = JavaLanguageVersion.of(21)` in `build.gradle` triggers Gradle's *own* toolchain auto-provisioning (via the `foojay-resolver-convention` plugin in `settings.gradle`) to fetch a JDK 21 for actual compilation — no manual JDK 21 install needed. `gradlew`/the wrapper jar already exist in the project; if they're ever missing, bootstrap by downloading a Gradle 8.12 zip to a **local** (non-UNC) scratch path, running `gradle wrapper --gradle-version 8.12` from there, then copying `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` into the project.
- **Reliable compile command**:
  ```
  export JAVA_HOME="/c/Users/nunes/.jdks/corretto-17.0.5"
  export PATH="$JAVA_HOME/bin:$PATH"
  cd /c/JavaProjects/CIO
  set -o pipefail
  ./gradlew compileJava --stacktrace > /tmp/compile.log 2>&1
  echo "REAL_EXIT_CODE=$?" >> /tmp/compile.log
  ```
  **The `set -o pipefail` and explicit `REAL_EXIT_CODE` echo are not optional.** Piping `./gradlew ... | tee log | tail` without `pipefail` reports the exit code of `tail`, not gradle — this produced one false "BUILD SUCCESSFUL"-looking result in this project's history when gradle had actually failed. Always grep/tail the log file itself for `BUILD SUCCESSFUL`/`BUILD FAILED`, don't trust a bare `$?` from a piped command.
  Gradle's dependency cache lives in the shared `~/.gradle` user home, not the project folder — a warm cache makes subsequent `compileJava` runs take single-digit seconds instead of ~15 minutes on a cold cache (first-time `createMinecraftArtifacts` — downloading Minecraft, mappings, and the full Create/Ponder/Flywheel/CEE dependency chain — is the slow part).
- Dependencies are pinned to specific **published CurseForge/Modrinth files or JitPack tags**, not the bleeding-edge git branch HEADs — see the comments in `build.gradle`/`gradle.properties` for exact project/file IDs and version numbers. This matters because:
  - **Power Grid's own `neoforge.mods.toml` lists Architectury API as a `type="required"` runtime mod dependency** — confirmed by reading that file directly. None of PG's code that this project actually touches imports Architectury directly, so this is easy to miss; without it, PG itself fails to load at runtime (not a compile-time symptom). `build.gradle` already has a `runtimeOnly "dev.architectury:architectury-neoforge:..."` line for this — don't remove it.
  - **CEE's published jar (currently 1.1.1) is a version behind the git branch HEAD (1.2.0)** that some of this project's API assumptions were originally checked against — see `cio-electroenergetics-api` for the specifics this already broke once (`InWorldNodeConnection`/`InWorldNodeData`).
  - `com.simibubi.create:create-...:slim` is pulled in with `transitive = false`, so Create's own transitive deps that this project's code actually needs (`ponder-neoforge`, `flywheel-neoforge-api`) are declared explicitly — don't remove them, they were added in response to real `class file for ... not found` compiler errors, not preemptively.
