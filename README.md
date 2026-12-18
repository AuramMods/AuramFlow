# AuramFlow

Client-side frame presentation for Auram, targeting Minecraft 1.20.1, Forge 47.4.10 and Java 17. There is no server component.

## Play and tune

Open **Options → Video Settings → AuramFlow → Overview** in Embeddium. Frame generation is on by default. Leave **Target FPS** on **Display Hz**, pick a preset and click **Apply**. Pick **Performance** for the cheapest frames, **Quality** if you can tolerate more delay for smoother edges, or leave **Balanced** on for a mix of the two.

Display Hz follows your monitor, including 120, 144, 240 and 360 Hz. If the driver reports no refresh rate, AuramFlow uses 120. Minecraft's FPS limit controls real renders separately. At 20 real FPS on a 120 Hz screen, AuramFlow aims for five extra images between renders. It adjusts as the game speeds up or slows down. You don't need to set a minimum rate, multiplier or time budget. With VSync on, the display refresh also limits a manually selected target. Faster native rendering passes through.

Every preset keeps the presenter running while the game is in focus, even when nothing changes. This uses more GPU power at rest. It also means the first missed refresh after a quiet spell gets a fill without a restart. In first person the presenter can show a turn as soon as Minecraft processes mouse movement, before the next world render finishes. It does not poll the mouse itself. A blocked game thread can still delay input, and a busy GPU can miss refreshes.

The minimap's **119 FPS  52G / 67R** means 52 generated world images and 67 real images submitted unchanged in the same second. A new render reprojected to another pose counts once, as G. You can see **120G / 0R** during a pan while Minecraft renders at 60 FPS. Check renderer production in Diagnostics for the source rate. Split and Detailed show **120/s  0G / 20R / 100H** for 20 real images and 100 held swaps. Unchanged fills, unconfirmed motion and UI-only redraws are holds. Compact and Total count G and R only. These are submission classifications, not pixel comparisons or measured panel scanout.

| Page | Things to try |
| --- | --- |
| Overview | Use **A/B: real only** and Apply for a reversible comparison. Check **Effective** for the actual path. **Frame generation** turns assistance off. **Minimap FPS** off restores FTB’s row. |
| Motion | Compare **Object motion** off and on near moving mobs. If turns overshoot, try **Camera timing → Blend**. Smaller sample spacing and more search steps cost GPU time. |
| Surfaces | **Hand motion** smooths swings and **Portal motion** follows linked Optics views. Both default on, including in Performance. Turn either off to hold those pixels at the latest real frame. |
| HUD | Compare rotating map, menu fades and book motion separately. Adjust the FPS format, anchor, offsets, scale and sample window. FTB’s map and FPS component must be visible. |
| Diagnostics | Select **Inspect** for a visual check, then return to **Normal** before measuring. **Record 10 seconds** starts on Apply. |

**Balanced** uses Auto with at most one refresh of intentional delay. **Performance** and **Low latency** predict without added buffering or object matching. Low latency keeps edge repair. **Quality** uses denser estimates and Blend, which trails by one render, up to 50 ms (16.7 ms at 60 FPS, 50 ms at 20). All modes can predict through a gap and take fresh mouse input. Under load, **Lite** drops optical searches and expensive repairs before lowering motion quality on known entities. It keeps the same output target. Fast reversals can still jump.

Changing a tuning control creates **Custom**. Switch back to Custom after testing presets to retrieve the last custom tuning. Apply a preset before tweaking it. **Undo** discards pending edits. **Restore defaults → Apply** also clears saved custom tuning. Changes persist in `config/auramflow.json`. When loading a 1.0.0 config, the old 120 target becomes Display Hz and the old pacing limits are ignored. Select 120 again if you want a fixed 120 target.

**Recovery:** If you can’t reach settings, add `-Dauramflow.disable=true` to this instance’s Java arguments in Prism and restart. This bypasses the shared context and shader export from launch. The in-game switch stops generation but keeps the shared rendering setup. Remove the argument and restart to enable it again.

**Report a problem:** Run the same short route twice, once with A/B enabled and once with it off. For each pass, select **Diagnostics → Record 10 seconds → Apply**, close settings immediately and reproduce the turn, stutter or UI change. Send the two `minecraft/logs/auramflow-*.json` files, what you saw, monitor/refresh, shader settings and a short clip if possible. The JSON contains hardware, settings and timings, not world images or chat. A normal game screenshot may show only the real render. See [QA results and limits](docs/QA-1.0.5.md).

## Build

Point `AURAM_MODS` at the pack's `minecraft/mods` directory, or pass `-PauramMods=/path/to/mods`. This supplies the installed Embeddium and Oculus APIs at compile time; no mod dependencies are redistributed.

```sh
./gradlew clean build
```

The release artifact is the reobfuscated `build/libs/AuramFlow-<version>.jar`. Inspect the manifest and `META-INF/mods.toml` when packaging. Building never modifies the pack.

## How it works

Frame generation starts enabled. The target is a ceiling on assisted presentation, not on faster native rendering. A four-slot GPU ring feeds the original window on a separate thread. Only Minecraft renders new world states. Its normal final blit still runs on the small producer surface: skipping its render-state cleanup can leave stale depth in subsequent real frames. Disabling generation stops the worker; `-Dauramflow.disable=true` bypasses the shared context from startup.

The render thread captures world color before the HUD, then the final composite. The presenter polls producer fences without blocking. It keeps a ready pair, checks the next offer and replaces stale pending work. Return fences protect texture reuse. The presenter uses captured FTB terrain, menu fade or Adapt book data without rerunning input or GUI callbacks. Unrecognized HUD pixels keep their latest composite color. Gameplay, screenshots and TAA history never consume a generated frame.

The presenter follows a monotonic display clock. Positive trace phases advance beyond the latest real ID. Negative phases interpolate toward that ID from its predecessor, accounting for motion already predicted. No generated frame becomes a source. After 200 ms without a fresh source the presenter waits rather than extrapolating through a stall. Cuts, resizes and shader changes break continuity. Faster real frames can arrive early without stopping the presentation thread.

The mouse hook reads aim after vanilla applies sensitivity, inversion and pitch limits. The presenter subtracts aim already in the selected source. The projected turn follows the full angle at 100% Camera strength. Travel limit bounds uncertain translation and object motion, not rotation. At the edges, previously visible pixels can fill some holes. Newly revealed terrain can still jump.

With Object motion on, AuramFlow checks local matches in both directions once per real pair, after removing camera motion. It checks depth and material before using a match, projects moving entities by identity, and tracks particle shapes separately. It samples these fields at display time. At rest the presenter keeps drawing and checks for moving masks asynchronously. A sparse check can miss small changes. It does not add a full render of delay just because the camera stopped.

With AuramBliss TAA, `AURAM_FLOW_V1` enables an extra output on composite6. It reuses the retired forward buffer on the opposite side of the ping-pong pair. RG is previous UV minus current UV, B is linear eye depth for ordinary geometry, A is a class. Inspect → Materials: black invalid, green terrain, blue sky, violet distant, red entity, orange emitter, cyan translucent, pink particle, yellow hand, gray portal. `AURAM_FLOW_WEATHER` lets composite11 export blue rain and white snow with backwards UV velocity per second. Older shaders have no separate weather vectors. Depth is logarithmic for display. Motion centers zero on gray. Without the surface contract the fallback is rotation. Use `sweep 60 0 0 0.035` for a lateral pass in the isolated fixture.

Hand motion tracks the center, tilt and spread of the first-person mask on the GPU. A single weapon can cross the screen center. With an offhand item, each half tracks independently. Item changes, missing masks and camera cuts discard the previous pose. Prediction is bounded, so a fast swing can still jump, especially when a blade turns edge-on. Overlapping hands can merge or clip. This does not change attack timing.

For portals, B is the current Optics view ID only after AuramBliss verifies the previous path. Zero means hold, including on older shaders. Valid interiors follow the portal's own projected motion during strafes and turns. Stationary color changes blend only between matching views. A newly visible rim, a changed link or a recursive view can stay at the latest real frame. Neither portals nor hands participate in the object search.

## Check Forge startup

Forge creates its splash vertex arrays and framebuffer on the original window. These objects belong to that context, even when the color texture is shared. AuramFlow runs Forge's progress tick, splash paint and cleanup there, then returns to Minecraft's render context for mod work and the two overlay draws. The splash texture crosses contexts with GPU fences.

To check the production jar on Java 17, build the isolated probe outside the mod:

```sh
probe=$(mktemp -d)
exportAsm=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
javac --add-exports "$exportAsm" -d "$probe/classes" tools/StartupContexts.java
printf 'Premain-Class: StartupContexts\n' > "$probe/manifest.mf"
jar --create --file "$probe/contexts.jar" --main-class StartupContexts --manifest "$probe/manifest.mf" -C "$probe/classes" .
```

In a disposable instance enable `earlyWindowControl=true` and `earlyWindowProvider="fmlearlywindow"` in `config/fml.toml` after fixture preparation. Add `--add-exports=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED` and `-javaagent:/absolute/path/to/contexts.jar` to the JVM. Once the overlay closes, run `java --add-exports "$exportAsm" -jar "$probe/contexts.jar" /path/to/console.log`. Repeat with `-Dauramflow.disable=true` and append `--native` to the checker command. The checker requires both overlay draws per paint, stable context ownership through cleanup, and one context only in bypass. Do not use the probe for pacing measurements.

## Reproduce a capture

For a disposable AuramBliss QA instance only, `./gradlew reobfQaJar` builds a separate `build/qa/FlowReplay-<version>.jar`. Supply both jars to the pack's hidden QA runner with separate `--mod` arguments. Once in the world, atomically rename a text file to `flow-command` in the fixture's game directory for each command, waiting for consumption and `FLOW_OK` before advancing. Try `open`, `list`, `meter=false`, `undo`, `list`, `sample=1500`, `apply`, `close`. Use the pack probe's `capture` between steps. A hidden window with no fullscreen modes cannot construct Embeddium's resolution slider; the probe reports this and opens the actual Embeddium extension pages without the vanilla pages. Do not install or release FlowReplay.

Use `tools/landmark.txt` as the runner's lifecycle script in a disposable ShaderLab world. After the final fill, send `focus`, `sweep 50 0.55 -24`, then `dump anylow` about 0.8 s into the sweep. The QA mod delays only its test render loop and sets yaw per render. Repeat at 60 and 80 with fresh labels. `sweep 0 0 0` ends the override. Use `blur`, `vsync true` and `resize 640 360` for lifecycle checks. `focus` only changes Minecraft's internal flag, not OS focus.

Use `tools/hand-portal.txt` for linked Optics views. Send `focus`, `vsync true`, `fov 85`, `sweep 20 0 0`. After the sword appears, send `swing spanstrike 116` or `swing spantail 190` (delay in ms before recording). Then send `sweep 20 0.6 -14` and `dump spanportal` about a second later. Run `python3 tools/surfaces.py /path/to/minecraft blade spanstrike` and repeat with `portal spanportal`. The checker tracks the colored marker between two real swaps. A swing can start outside a short capture, so inspect the printed positions and adjust the delay. Repeat with the two Surfaces switches off, fresh labels and `--held`. See [hand and portal measurements](docs/QA-1.0.4.md).

`python3 tools/landmark.py /path/to/fixture/minecraft anylow` (Pillow) matches six consecutive back-buffer copies to the swap trace and checks the red edge moves between real samples. Inspect the images too. `python3 tools/timeline.py /path/to/fixture/minecraft/flow.csv --first 100 --last 300` reports rates and spacing for the selected real IDs. Exclude startup, readbacks and setting changes from performance samples. Times are CPU timestamps of swap returns, not photon or input latency.

Use `sweep 45:90 0.25 -24` to vary the requested rate continuously. `dump spanpan` starts on a real frame and records ten swaps instead of six. For stationary rain, set rain in the test world, issue `sweep 20 0 -8`, then `dump spanrain`. At 1920 × 1200 run `python3 tools/scene.py /path/to/fixture/minecraft spanrain --crop 200 700 1540 1080` (Pillow and NumPy). It checks progressive changes in world pixels between real endpoints. Choose a HUD-free area with visible weather at other resolutions.

For the idle-to-turn test use `focus`, `vsync true`, `fov 110`, `sweep 20 0 -8`, `freeze true`. Wait two seconds, then send `dump anyhold` followed one second later by `flick 80`. Only the QA jar freezes input textures, feeds a synthetic X delta through `MouseHandler.turnPlayer` and delays the next render for 85 ms. Compare `anyhold` and `anyflick` with the `FLOW_FLICK` timestamps in `console.log` and swap times in `flow.csv`. Look for identical holds followed by changing world pixels on the same source ID before rendering resumes. Send `freeze false`, `sweep 20 50 -8`, `dump spanfast` to test 50° turns per real frame. Finish with `sweep 0 0 0` and `blur`.

For normal player captures, run `python3 tools/feedback.py --start 3 /path/to/minecraft/logs/auramflow-*.json`. This skips the first three seconds for leaving the options screen. Renderer production can exceed R because of reprojection and skipped sources. `renderToSwapUs` starts at game rendering, `ageUs` at submission. `lastGpuUs` is the most recent asynchronous measurement, not a new sample on every swap. Zero means unavailable. See [reference and replay commands](docs/Reference.md) for repeatable checks.
