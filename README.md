# AuramFlow

Client-side frame presentation for Auram, targeting Minecraft 1.20.1, Forge 47.4.10 and Java 17. There is no server component.

## Build

Point `AURAM_MODS` at the pack's `minecraft/mods` directory, or pass `-PauramMods=/path/to/mods`. This supplies the installed Embeddium API at compile time; no mod dependencies are redistributed.

```sh
./gradlew clean build
```

The release artifact is the reobfuscated `build/libs/AuramFlow-<version>.jar`. Inspect the manifest and `META-INF/mods.toml` when packaging. Building never modifies the pack.

## In-game checks

Video Settings → AuramFlow controls the readout in the existing FTB Chunks minimap FPS row. G and R count generated and real submissions over the same sampling window. They do not measure panel scanout. Turning the readout off restores the pack's normal FPS row. Embeddium Apply saves changes to `config/auramflow.json`; Undo discards pending edits.

For a disposable AuramBliss QA instance only, `./gradlew reobfQaJar` builds a separate `build/qa/FlowReplay-<version>.jar`. Supply both jars to the pack's hidden QA runner with separate `--mod` arguments. Once in the world, atomically rename a text file to `flow-command` in the fixture's game directory for each command, waiting for consumption and `FLOW_OK` before advancing. Try `open`, `list`, `meter=false`, `undo`, `list`, `sample=1500`, `apply`, `close`. Use the pack probe's `capture` between steps. A hidden window with no fullscreen modes cannot construct Embeddium's resolution slider; the probe reports this and opens the actual Embeddium extension pages without the vanilla pages. Do not install or release FlowReplay.
