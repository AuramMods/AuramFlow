# AuramFlow

Client-side frame presentation for Auram, targeting Minecraft 1.20.1, Forge 47.4.10 and Java 17. There is no server component.

## Play

Open **Options → Video Settings → AuramFlow → Frame Gen**. **Frame generation** is on by default. Uncheck it and click **Apply** for real frames only. **Undo** discards an unapplied change.

With a compatible AuramBliss, both modes use the same [presentation shader](docs/Presentation.md). Turning generation off stops interpolation immediately, without a shader reload. It keeps the shaderpack's sharpening, grading, motion blur and camera effects. TAA and temporal upscaling still accumulate only real samples. Flow reconstructs intermediate views from their detail before applying the display effects and HUD. See the [QA results and test card](docs/QA-Presentation.md).

AuramFlow follows the display refresh rate (120 Hz if unavailable). Minecraft's FPS cap controls real rendering independently. At 20 real FPS on a 120 Hz screen, Flow aims to add five images per render. It stays ready while idle, which costs power. It cannot make Minecraft process input faster or guarantee every refresh on a busy GPU.

**Maximum added latency** defaults to **50 ms** (0–150 ms). It limits how long Flow interpolates after Minecraft submits a render, including time spent in the queue. It is a ceiling, not a fixed delay. At 60 FPS a turn normally takes about 17 ms to play out. At 15 FPS Flow compresses the 67 ms turn into at most 50 ms and holds the last angle until another render arrives. Lower it for faster catch-up, raise it for smoother motion at low FPS, or choose 0 ms to use the latest ready render without interpolation. Click **Apply** to change it in game.

Flow only uses two real views. It never predicts mouse or controller movement. The limit applies to scheduled interpolation, not time spent processing input, rendering, waiting for the GPU or refreshing the screen. If a render is already over budget when it becomes available, Flow shows it without further smoothing.

The minimap reads **120 FPS (60r+60g)**. In the last second, 60 new Minecraft renders reached the window and Flow added 60 motion frames between them. The first use of a new render counts as **r** even when reprojected. Repeated holds, UI-only fills, failed swaps and skipped renders don't add FPS. A still scene with 20 new renders and 100 holds reads **20 FPS (20r+0g)**. These are successful window submissions, not panel scanout or a prediction of performance with Flow off.

Flow adjusts matching density to resolution and backs off expensive searches and repairs when GPU time or missed deadlines indicate pressure. It retries full quality automatically without lowering the refresh target. Old presets and HUD overrides no longer affect play. An existing disabled or real-only choice stays off. Applying a change saves `enabled` and `maxLatencyMs` to `config/auramflow.json`.

**Recovery:** If you can’t reach settings, add `-Dauramflow.disable=true` to this instance’s Java arguments in Prism and restart. This bypasses the shared context and shader export from launch. The in-game switch stops generation but keeps the shared rendering setup. Remove the argument and restart to enable it again.

**Report a problem:** Run `/auramflow record` in chat, then reproduce the problem for 10 seconds. Repeat with generation off. Send the `minecraft/logs/auramflow-*.json` files, monitor refresh, shader settings and a clip if possible. The client command records timing and device information, not images or chat. F2 captures the next frame Flow submits to the window, including the HUD. It can be a real or generated frame. If Flow is off or the presenter is unavailable, Minecraft takes its usual screenshot.

**Render on two threads** (Apple silicon with GLA) is on by default and works while frame generation is on. It moves Apple's graphics driver work off Minecraft's render thread. Turn it off on the same page if objects flicker or go missing. The change applies on the next frame. See [how it works](#command-thread).

When the game loses focus, Flow stops generating and lets Dynamic FPS set the render rate. Below 15 FPS, Minecraft can still run its window loop 15 times a second. Flow ignores the skipped renders, so those iterations don't inflate the minimap counter.

## Build

Point `AURAM_MODS` at the pack's `minecraft/mods` directory, or pass `-PauramMods=/path/to/mods`. This supplies the installed Embeddium and Oculus APIs at compile time; no mod dependencies are redistributed.

```sh
./gradlew clean build
```

The release artifact is the reobfuscated `build/libs/AuramFlow-<version>.jar`. Inspect the manifest and `META-INF/mods.toml` when packaging. Building never modifies the pack.

## How it works

Frame generation starts enabled. The target is a ceiling on assisted presentation, not on faster native rendering. A four-slot GPU ring feeds the original window on a separate thread. Only Minecraft renders new world states. Its normal final blit still runs on the small producer surface: skipping its render-state cleanup can leave stale depth in subsequent real frames. Disabling generation stops the worker; `-Dauramflow.disable=true` bypasses the shared context from startup.

The render thread captures clean scene color, the native world backdrop and the final composite. The presenter polls producer fences without blocking. It keeps a ready pair, checks the next offer and replaces stale pending work. Return fences protect texture reuse. The presenter uses HUD opacity to replace the world behind translucent UI. It uses captured FTB terrain, menu fade or Adapt book data without rerunning input or GUI callbacks. Gameplay and TAA history never consume a generated frame.

For Auram's rotating minimap, Flow replaces the scenery behind the feathered rim even when the player moves without turning. The two existing map captures supply the original background and the blended map. Auram's terrain draw writes its opacity to alpha, so the presenter adds `(new background - old background) * (1 - opacity)` to the captured color. At the circumference it samples a single texel to avoid filtering in the untouched framebuffer's alpha. Labels and the player dot drawn after capture stay in place.

The presenter advances a sample clock between captured views. Phase −1 is the earlier pose and 0 is the later one. It carries unused time into the next pair instead of restarting motion at each handoff. It finishes the current turn unless a newer render needs the remaining latency budget, a cut occurs or native rendering catches up. Late renders can leave the camera at the endpoint. After 200 ms without a fresh source the presenter waits. Cuts, resizes and shader changes break continuity.

The camera follows the shortest rotation between real views, without a mouse hook or a pixel limit on the turn. The shader projects the same direction into both real images. Where a turn exposes an edge it uses the other view and feathers the overlap on static surfaces. If neither view covers a corner it mirrors nearby pixels. Corners, moving objects and changes in lighting can still show errors. With the clean contract, AuramBliss applies motion blur after interpolation using the elapsed time between presented poses.

AuramFlow checks local matches in both directions once per real pair, after removing camera motion. It checks depth and material before using a match, projects moving entities by identity, and tracks particle shapes separately. The bound on uncertain translation and object motion scales with image height. It samples these fields at display time. At rest the presenter keeps drawing and checks for moving masks asynchronously. A sparse check can miss small changes.

For digging and breaking blocks, Flow tracks each Fancy Block Particles cube by identity. It interpolates the cube's position, rotation and size between two real renders, even with the camera still. It uses the visible faces from those renders and fills the old footprints from the other view or nearby scenery. This uses the existing latency budget. New fragments need two samples, and parts hidden in both views can still pop in. See the [debris replay](docs/Reference.md#block-debris).

In first person, Flow uses the player's movement and AuramBliss's light direction to move the [player shadow](docs/Reference.md#player-shadow) across nearby opaque terrain. It changes the shading at each ground point, not the position of the ground texture. It doesn't render another shadow map or delay the camera. A limb swinging in place or a shadow crossing a ledge can still step.

When you move past a block, Flow projects the intermediate camera position into both real views. It uses each view's eye depth to locate the surface, checks that it projects back to the requested pixel and chooses the nearer visible surface. Water and glass follow the same translation as land at the same depth. If neither view gives a reliable hit at a branch edge, Flow looks for nearby pixels marked as sky before falling back to the old motion vectors. It never paints sky over a confirmed foreground hit. Thin branches and scenery hidden in both views can still pop into view. See the [block and tree tests](docs/Reference.md#close-terrain).

`AURAM_FLOW_V1` enables an extra output on composite6 with TAA, or without TAA when `AURAM_FLOW_CAMERA_V1` is available. It reuses the retired forward buffer on the opposite side of the ping-pong pair. RG is previous UV minus current UV, B is linear eye depth for ordinary geometry, A is a class. QA `debug=MATERIAL`: black invalid, green terrain, blue sky, violet distant, red entity, orange emitter, cyan translucent, pink particle, yellow hand, gray portal. `AURAM_FLOW_WEATHER` lets composite12 export blue rain and white snow with backwards UV velocity per second. Older shaders have no separate weather vectors. Depth is logarithmic for display. Motion centers zero on gray. Without the surface contract the fallback is rotation. Use `sweep 60 0 0 0.035` for a lateral pass in the isolated fixture.

Hand motion tracks the center, tilt and spread of the first-person mask on the GPU. A single weapon can cross the screen center. With an offhand item, each half tracks independently. Item changes, missing masks and camera cuts discard the previous pose. A fast swing can still jump when a blade turns edge-on. Overlapping hands can merge or clip. This does not change attack timing.

For portals, B is the current Optics view ID only after AuramBliss verifies the previous path. Zero means hold, including on older shaders. Valid interiors follow the portal's own projected motion during strafes and turns. Stationary color changes blend only between matching views. A newly visible rim, a changed link or a recursive view can stay at the latest real frame. Neither portals nor hands participate in the object search.

## Command thread

In Auram about 40% of the render thread's time went into Apple's OpenGL driver. Apple's own multithreaded engine renders black under GLA, because GLA calls driver functions that skip its queue. Flow puts a small library in front of GLA instead.

- Calls that return nothing are copied into a ring and return at once. One worker owns the render context and replays them in order.
- Calls that return a value wait for the worker. Most are state queries, so the library mirrors that state and answers them itself. It asks the driver once when it does not know.
- Fences become slots. The worker watches them and marks them as they signal, so polling never waits.
- The render thread is never more than one frame ahead of the worker.
- While frame generation runs, the presenter, the worker and the render thread have real-time priority, as audio threads do. On a busy Mac normal threads often get a core 10 ms late or worse. Each frame passes through all three, so the delays add up. The render thread goes back to normal for menus and loading.

Only the thread that handed over its context is redirected. The presenter and other threads go straight to GLA. `Display.onWindow` takes the context back before any switch. Code that makes another context current on the render thread has to do the same.

The source is in `src/main/native/commandthread`. `build.sh` rebuilds the bundled library, and `build.sh gl.xml` also regenerates the forwarding table. After any change, run the checker with a copy of `libgla.dylib`. It draws through every path, fuzzes the mirror against the driver and relays fences between two contexts:

```sh
clang -O1 -w src/main/native/commandthread/check.c -framework OpenGL -o /tmp/check
/tmp/check src/main/resources/natives/macos-arm64/libauramgl.dylib /path/to/libgla.dylib thread
```

`glt_verify(1)` makes the running game compare every mirrored answer with the driver and log differences.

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

For a disposable AuramBliss QA instance only, `./gradlew reobfQaJar` builds a separate `build/qa/FlowReplay-<version>.jar`. Supply both jars to the pack's hidden QA runner with separate `--mod` arguments. Once in the world, atomically rename a text file to `flow-command` in the fixture's game directory for each command, waiting for consumption and `FLOW_OK` before advancing. Try `open`, `list`, `enabled=false`, `undo`, `list`, `enabled=false`, `apply`, `close`. Reopen the page and apply `enabled=true` to resume. The replay jar alone translates historical experiment commands (including `preset`, `debug`, `target`, `hands` and `portals`) to temporary overrides. They are not saved. Use the pack probe's `capture` between steps. A hidden window with no fullscreen modes cannot construct Embeddium's resolution slider; the probe reports this and opens the actual Embeddium extension pages without the vanilla pages. Do not install or release FlowReplay.

Use `tools/landmark.txt` as the runner's lifecycle script in a disposable ShaderLab world. After the final fill, send `focus`, `sweep 50 0.55 -24`, then `dump anylow` about 0.8 s into the sweep. The QA mod delays only its test render loop and sets yaw per render. Repeat at 60 and 80 with fresh labels. `sweep 0 0 0` ends the override. Use `blur`, `vsync true` and `resize 640 360` for lifecycle checks. `focus` only changes Minecraft's internal flag, not OS focus.

For Dynamic FPS, include the pack's `dynamic-fps` jar with `--mod` and `minecraft/config/dynamic_fps.json` with `--config` in the landmark run. Run `python3 tools/replay.py <work> tools/background.replay` during startup, then `python3 tools/background.py <work>` after shutdown. The replay invokes the installed window callbacks without changing OS focus. It checks ten successive pillar positions, swap rates, the minimap meter, minimized silence and generation after refocus. Repeat with a disposable 5 FPS unfocused target to exercise skipped renders.

Use `tools/hand-portal.txt` for linked Optics views. Send `focus`, `vsync true`, `fov 85`, `sweep 20 0 0`. After the sword appears, send `swing spanstrike 116` or `swing spantail 190` (delay in ms before recording). Then send `sweep 20 0.6 -14` and `dump spanportal` about a second later. Run `python3 tools/surfaces.py /path/to/minecraft blade spanstrike` and repeat with `portal spanportal`. The checker tracks the colored marker between two real swaps. A swing can start outside a short capture, so inspect the printed positions and adjust the delay. Repeat with `open`, `hands=false`, `portals=false`, `apply`, `close`, fresh labels and `--held`. See [hand and portal measurements](docs/QA-1.0.4.md).

`python3 tools/landmark.py /path/to/fixture/minecraft anylow` (Pillow) matches six consecutive back-buffer copies to the swap trace and checks the red edge moves between real samples. Inspect the images too. `python3 tools/timeline.py /path/to/fixture/minecraft/flow.csv --first 100 --last 300` reports rates and spacing for the selected real IDs. Exclude startup, readbacks and setting changes from performance samples. Times are CPU timestamps of swap returns, not photon or input latency.

Use `sweep 45:90 0.25 -24` to vary the requested rate continuously. `dump spanpan` starts on the next swap and records ten swaps instead of six. For stationary rain, set rain in the test world, issue `sweep 20 0 -8`, then `dump spanrain`. At 1920 × 1200 run `python3 tools/scene.py /path/to/fixture/minecraft spanrain --crop 200 700 1540 1080` (Pillow and NumPy). It checks progressive changes in world pixels between real endpoints. Choose a HUD-free area with visible weather at other resolutions.

For the idle-to-turn test use `focus`, `vsync true`, `fov 110`, `sweep 20 0 -8`, `freeze true`. Wait two seconds, then send `dump anyhold`, `freeze false`, `flick 80 spanmouse`. The QA jar feeds a synthetic X delta through `MouseHandler.turnPlayer` and delays the next render for 85 ms. During a recording, check that the camera holds until the new source, then reaches the captured angle without overshoot. Send `sweep 20 50 -8`, `dump spanfast` to test 50° turns per real frame. Use `screenshot spin` to exercise Minecraft's screenshot path alongside an independent window capture. Finish with `sweep 0 0 0` and `blur`.

For normal player captures, run `python3 tools/feedback.py --start 3 /path/to/minecraft/logs/auramflow-*.json`. This skips the first three seconds. The report separates the minimap breakdown from raw swap paths. A first presentation can take the generated path and still count as a new render. Renderer production can exceed r if sources are skipped. `renderToSwapUs` starts at game rendering, `ageUs` at submission. `lastGpuUs` is the most recent asynchronous measurement, not a new sample on every swap. Zero means unavailable. See [reference and replay commands](docs/Reference.md) for repeatable checks.
