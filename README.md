# AuramFlow

Client-side frame presentation for Auram, targeting Minecraft 1.20.1, Forge 47.4.10 and Java 17. There is no server component.

## Play and tune

Open **Options → Video Settings → AuramFlow → Overview** in Embeddium. Start with **Balanced** and **Auto**. The target of 120 FPS applies to assisted output. Your game cap and, by default, your monitor refresh can lower it. Faster native rendering still passes through. A 60 Hz screen with VSync on won’t show 120 separate updates. Leave Minecraft’s cap at least as high as your desired output; setting it to 60 isn’t a way to request 60 real plus 60 generated.

The minimap’s existing FPS row shows, for example, **119 FPS  52G / 67R**. That’s 52 synthesized world frames plus 67 distinct real frames over the same second. These are successful window swap submissions, not measured panel scanout. Repeats, debug redraws and UI-only updates don’t add to G. A stationary view can legitimately show 0G. The mod doesn’t increase the game tick rate or sample input again.

| Page | Things to try |
| --- | --- |
| Overview | Use **A/B: real only** and Apply for a reversible comparison. Check **Effective** for the actual path. **Frame generation** turns assistance off. **Minimap FPS** off restores FTB’s row. |
| Pacing | Start with two fills, 25 ms maximum age and a 30 FPS floor. Reduce fills or age if turns overshoot. Lite skips search and repair. Backoff stops generating. Swap backlog also suspends capture until recovery. |
| Motion | Compare **Object motion** off and on at a fence with moving mobs. Smaller sample spacing and more search steps cost GPU time. Turn down prediction if direction changes feel loose. |
| Surfaces | Keep hands, portal interiors and fire protection on initially. Compare depth tolerance and repair on thin geometry. Water and particles can follow rotation instead of unreliable depth. |
| HUD | Compare rotating map, menu fades and book motion separately. Adjust the FPS format, anchor, offsets, scale and sample window. FTB’s map and FPS component must be visible. |
| Diagnostics | Select **Inspect** for a visual check, then return to **Normal** before measuring. **Record 10 seconds** starts on Apply. |

**Low latency** predicts at most one fill with an 11 ms horizon and no object search. **Quality** interpolates between known frames, allowing up to 20 ms of delay and a denser search. **Performance** keeps prediction but skips search and repair. Adjusting a tuning control creates **Custom**. Switch back to Custom after testing presets to retrieve the last custom tuning. Apply a preset before tweaking it. **Undo** discards pending edits. **Restore defaults → Apply** also clears saved custom tuning. Changes persist in `config/auramflow.json`.

**Recovery:** If you can’t reach settings, add `-Dauramflow.disable=true` to this instance’s Java arguments in Prism and restart. This bypasses the shared context and shader export from launch. The in-game switch stops generation but keeps the shared rendering setup. Remove the argument and restart to enable it again.

**Report a problem:** Run the same short route twice, once with A/B enabled and once with Balanced. For each pass, select **Diagnostics → Record 10 seconds → Apply**, close settings immediately and reproduce the turn, stutter or UI change. Send the two `minecraft/logs/auramflow-*.json` files, what you saw, monitor/refresh, shader settings and a short clip if possible. The JSON contains hardware, settings and timings, not world images or chat. A normal game screenshot may show only the real render. See [QA results and limits](docs/QA.md).

## Build

Point `AURAM_MODS` at the pack's `minecraft/mods` directory, or pass `-PauramMods=/path/to/mods`. This supplies the installed Embeddium and Oculus APIs at compile time; no mod dependencies are redistributed.

```sh
./gradlew clean build
```

The release artifact is the reobfuscated `build/libs/AuramFlow-<version>.jar`. Inspect the manifest and `META-INF/mods.toml` when packaging. Building never modifies the pack.

## How it works

Frame generation starts enabled. The target is a ceiling on assisted presentation, not on faster native rendering. A four-slot GPU ring feeds the original window on a separate thread. Only Minecraft renders new world states. Its normal final blit still runs on the small producer surface: skipping its render-state cleanup can leave stale depth in subsequent real frames. Disabling generation stops the worker; `-Dauramflow.disable=true` bypasses the shared context from startup.

The render thread captures world color before the HUD, then the final composite. A single pending offer replaces stale work. GPU fences protect each handoff in both directions. The presenter uses captured FTB terrain, menu fade or Adapt book data without rerunning input or GUI callbacks. Unrecognized HUD pixels keep their latest composite color. Gameplay, screenshots and TAA history never consume a generated frame.

Auto and Predict start from the latest real frame. Interpolate deliberately delays the world to put an intermediate sample between **two known renders**. Its delay is a budget, not a fixed sleep. A short budget or a busy renderer can leave no time for an extra frame. Interpolation uses the newer UI and rejects mismatched depth, material and color history. Positive trace phases predict past the current real ID; negative phases interpolate toward that ID from its predecessor. No generated frame becomes a source.

With AuramBliss TAA, `AURAM_FLOW_V1` enables an extra output on composite6. It reuses the retired forward buffer on the opposite side of the ping-pong pair. RG is previous UV minus current UV, B is linear eye depth, A is a class. Inspect → Materials: black invalid, green terrain, blue sky, violet distant, red entity, orange emitter, cyan translucent, pink particle, yellow hand, gray portal. Depth is logarithmic for display. Motion centers zero on gray. Without this contract the fallback is camera rotation only. Use `sweep 60 0 0 0.035` for a lateral pass in the isolated fixture.

## Reproduce a capture

For a disposable AuramBliss QA instance only, `./gradlew reobfQaJar` builds a separate `build/qa/FlowReplay-<version>.jar`. Supply both jars to the pack's hidden QA runner with separate `--mod` arguments. Once in the world, atomically rename a text file to `flow-command` in the fixture's game directory for each command, waiting for consumption and `FLOW_OK` before advancing. Try `open`, `list`, `meter=false`, `undo`, `list`, `sample=1500`, `apply`, `close`. Use the pack probe's `capture` between steps. A hidden window with no fullscreen modes cannot construct Embeddium's resolution slider; the probe reports this and opens the actual Embeddium extension pages without the vanilla pages. Do not install or release FlowReplay.

Use `tools/landmark.txt` as the runner's lifecycle script in a disposable ShaderLab world. After the final fill, send `focus`, `sweep 50 0.55 -24`, then `dump anylow` about 0.8 s into the sweep. The QA mod delays only its test render loop and sets yaw per render. Repeat at 60 and 80 with fresh labels. `sweep 0 0 0` ends the override. Use `blur`, `vsync true` and `resize 640 360` for lifecycle checks. `focus` only changes Minecraft's internal flag, not OS focus.

`python3 tools/landmark.py /path/to/fixture/minecraft anylow` (Pillow) matches six consecutive back-buffer copies to the swap trace and checks the red edge moves between real samples. Inspect the images too. `python3 tools/timeline.py /path/to/fixture/minecraft/flow.csv --first 100 --last 300` reports rates and spacing for the selected real IDs. Exclude startup, readbacks and setting changes from performance samples. Times are CPU timestamps of swap returns, not photon or input latency.

For normal player captures, run `python3 tools/feedback.py --start 3 /path/to/minecraft/logs/auramflow-*.json`. This skips the first three seconds for leaving the options screen. The renderer production count can exceed R if a newer real frame overtakes a pending one. `renderToSwapUs` starts at game rendering, `ageUs` at submission. `lastGpuUs` is the most recent asynchronous synthesis measurement, not a new sample on every swap. Zero means unavailable. Use the path and tier breakdown to distinguish missing headroom from an inactive path.
