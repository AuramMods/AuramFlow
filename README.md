# AuramFlow

Client-side frame presentation for Auram, targeting Minecraft 1.20.1, Forge 47.4.10 and Java 17. There is no server component.

## Build

Point `AURAM_MODS` at the pack's `minecraft/mods` directory, or pass `-PauramMods=/path/to/mods`. This supplies the installed Embeddium and Oculus APIs at compile time; no mod dependencies are redistributed.

```sh
./gradlew clean build
```

The release artifact is the reobfuscated `build/libs/AuramFlow-<version>.jar`. Inspect the manifest and `META-INF/mods.toml` when packaging. Building never modifies the pack.

## In-game checks

Frame generation starts enabled. The target is a ceiling on assisted presentation, not on faster native rendering. A four-slot GPU ring feeds the original window on a separate thread. Only Minecraft renders new world states. Its normal final blit still runs on the small producer surface: skipping its render-state cleanup can leave stale depth in subsequent real frames. Disabling generation stops the worker; `-Dauramflow.disable=true` bypasses the shared context from startup.

Video Settings → AuramFlow controls the readout in the existing FTB Chunks minimap FPS row. G and R count generated and real submissions over the same sampling window. They do not measure panel scanout. Turning the readout off restores the pack's normal FPS row. Embeddium Apply saves changes to `config/auramflow.json`; Undo discards pending edits.

Auto and Predict start from the latest real frame. Interpolate deliberately delays the world to put an intermediate sample between **two known renders**. Its delay is a budget, not a fixed sleep. A short budget or a busy renderer can leave no time for an extra frame. Interpolation uses the newer UI and rejects mismatched depth, material and color history. Positive trace phases predict past the current real ID; negative phases interpolate toward that ID from its predecessor. No generated frame becomes a source.

With AuramBliss TAA, `AURAM_FLOW_V1` enables an extra output on composite6. It reuses the retired forward buffer on the opposite side of the ping-pong pair. RG is previous UV minus current UV, B is linear eye depth, A is a class. Inspect → Materials: black invalid, green terrain, blue sky, violet distant, red entity, orange emitter, cyan translucent, pink particle, yellow hand, gray portal. Depth is logarithmic for display. Motion centers zero on gray. Without this contract the fallback is camera rotation only. Use `sweep 60 0 0 0.035` for a lateral pass in the isolated fixture.

For a disposable AuramBliss QA instance only, `./gradlew reobfQaJar` builds a separate `build/qa/FlowReplay-<version>.jar`. Supply both jars to the pack's hidden QA runner with separate `--mod` arguments. Once in the world, atomically rename a text file to `flow-command` in the fixture's game directory for each command, waiting for consumption and `FLOW_OK` before advancing. Try `open`, `list`, `meter=false`, `undo`, `list`, `sample=1500`, `apply`, `close`. Use the pack probe's `capture` between steps. A hidden window with no fullscreen modes cannot construct Embeddium's resolution slider; the probe reports this and opens the actual Embeddium extension pages without the vanilla pages. Do not install or release FlowReplay.

Use `tools/landmark.txt` as the runner's lifecycle script in a disposable ShaderLab world. After the final fill, send `focus`, `sweep 50 0.55 -24`, then `dump anylow` about 0.8 s into the sweep. The QA mod delays only its test render loop and sets yaw per render. Repeat at 60 and 80 with fresh labels. `sweep 0 0 0` ends the override. Use `blur`, `vsync true` and `resize 640 360` for lifecycle checks. `focus` only changes Minecraft's internal flag, not OS focus.

`python3 tools/landmark.py /path/to/fixture/minecraft anylow` (Pillow) matches six consecutive back-buffer copies to the swap trace and checks the red edge moves between real samples. Inspect the images too. `python3 tools/timeline.py /path/to/fixture/minecraft/flow.csv --first 100 --last 300` reports rates and spacing for the selected real IDs. Exclude startup, readbacks and setting changes from performance samples. Times are CPU timestamps of swap returns, not photon or input latency. The native startup bypass has no presenter trace.
