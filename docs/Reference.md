# Grading the display-time warp

Run from AuramFlow with JDK 17, a desktop GL context, the pack dependencies used by the build, Python 3, NumPy and Pillow. This test uses a hidden GLFW window, never a Minecraft instance. It lives in the test source set. It does not put readbacks, reference scenes or benchmark switches in the mod jar.

```sh
results=$(mktemp -d)
./gradlew reference --args="$results/smoke direct quick 320"
python3 tools/reference.py "$results/smoke"
for variant in direct off optical light clamp hold; do
  ./gradlew reference --args="$results/$variant $variant full 640 6"
done
python3 tools/reference.py "$results"/{direct,off,optical,light,clamp,hold}
for variant in direct light off; do
  ./gradlew reference --args="$results/cost-$variant $variant timing 1280 6"
done
python3 tools/reference.py "$results"/cost-*
```

Use a separate directory per run. `quick` runs four scenes. `full` adds a mixed scene at three refresh rates, a reversal, a source interruption and a portal fixture. Allow about 600 MiB per full 320-wide run. `timing` skips image readbacks and truth, uses the same GL shaders and reports available asynchronous GPU samples, not panel cadence. Repeat at a common width and compare medians; the first pair can include shader initialization. Specify a final spacing argument, for example `... timing 1280 4`, for the search density experiment. All variants share the interpolation clock. `bufferMs` measures deadline minus sample time, generally one source interval. The simulated submit lag is zero. These measurements exclude real rendering, the desktop compositor and input latency.

The CPU fixture evaluates a fixed perspective, camera and analytic materials at explicit nanosecond times. There is no random state, TAA, simulation tick, exposure adaptation, shader clock or mouse input. Only the two latest real snapshots reach `Trajectory`, `Warp`, surface matching, hand reconstruction and composition. At 60→360, source times fall on every sixth reference tick. The harness renders the separate answer at the *requested* time after synthesis. A second image is the latest real frame. The answer's material labels live in its alpha channel, never in the solver. This grades the estimator and shader under known inputs, not the presenter, query readiness, actual game materials or gameplay. Use the isolated game runs alongside it. `off` disables object and hand estimation, `light` selects the low-cost shader path, `hold` deliberately freezes each source, `clamp` reproduces the old 15.94° pre-phase restriction, not the entire historical release. To compare the old search, run this same fixture at its introduction commit.

`optical` omits entity transform hints while keeping image matching. The full run also tests rain, snow and a 330°/s pan with moving foregrounds. Allow about 3 GiB per 640-wide variant. Repeat `direct` at width 1280. For the previous single-direction search use commit `4d7e2f3`, width 320, and compare only common fixtures.

Before scoring scenes, `quick` and `full` check both the full and light shaders. A two-axis gradient turns 10° left and right with 3° of opposing pitch and no other view to fill the edges. The center must move without a discontinuity. A second fixture labels the two real views with different colors and a coordinate ramp. At ±6° and ±78° it checks the projected sample, recovery of exposed pixels and continuity across the overlap, including skipped source IDs. Neither test measures reconstruction of unseen content.

### Block debris

`direct quick` and `direct full` check two independently rotating cubes that change size or cross in depth over a 66.7 ms gap. The CPU raycasts five withheld poses. The real inputs include a one-pixel color fringe outside the depth silhouette. The test counts missing and extra fragment pixels, including wrong identities, and checks that the foreground fence and HUD stripe stay visible. It runs with a fixed camera and with a 12° turn plus strafe, on both full and light paths. `timing` measures the display pass with the pair already prepared.

At 640×360 on an M4 Max, the stationary test found all 2,297 expected pixels with 19 extra, down from 547 extra without fringe cleanup. The moving test found all 2,438 with eight extra. Neither path covered the fence or HUD. These numbers describe silhouettes, not texture accuracy.

For the [isolated game replay](#isolated-game-replay), use `tools/debris.txt` for the lifecycle and `tools/debris.replay` for the controller. `debris span20 330` calls Minecraft's destroy effect with red concrete three blocks ahead, then arms ten pre-swap captures after 330 ms. The optional `crack` argument uses the targeted block instead. The fixture faces a white wall for breaking, then turns around to dig at a red block. It needs Fancy Block Particles and the AuramBliss surface export. Particle trajectories are random.

At 854×480, compare consecutive images **with the same source ID** in `spanidle`, `spanidle2`, `span20` and `spanlast` against `spanoff` (object motion disabled). Inspect `spanpan` for trails and `spandig*` for individual chips. Use `python3 tools/scene.py "$out/game/minecraft" span20 --crop 300 125 540 340` to count changing pixels, then repeat with `spanoff --held` and the same crop. Exclude the first burst while the world settles. Check the images as well: a changing pixel count alone cannot distinguish movement from a duplicate silhouette.

### Player shadow

`direct quick` and `direct full` strafe across textured ground, then combine a jump, strafe and 12° turn. Each path grades five withheld poses over 66.7 ms, with and without the previous player sample. `wrong` counts missing and extra shaded pixels. `texture` measures mean absolute red-channel error under the expected shadow. `covered` checks the HUD and an unrelated color change outside the footprint. `timing` compares draws after pair preparation, without readback.

The shader compares the two real colors at the same terrain point. For a lighting change near the projected body, it checks whether that change continues ahead of or behind the point along the player's projected travel. These probes choose the blend between the two local colors. They never supply the ground texture. The method assumes a locally level receiver. It skips discontinuous pairs, conflicting depths, grazing light and projected steps over one block.

For the [isolated game replay](#isolated-game-replay), pair `tools/shadow.txt` with `tools/shadow.replay` at 854×480. At fixed yaw and sun angle, the head shadow should stay nearly still on screen while the block outline moves. Inspect `spansouth` for the feet. For the north-facing spans run:

```sh
python3 tools/shadow.py "$out/game/minecraft" spannorth spannorth2 spanfast spanfast2 spanoff spanoff2 spanrestored spanrestored2
```

The tool measures the cool shadow on white concrete in a strip across the head. It reports the center range, median width and jumps at real-source changes in 480p pixels. `armRange` measures how far the right edge of the arm and book moves, using the 99th percentile of shaded columns in the lower strip. `spanoff` disables object motion in the replay. Check width as well as drift: two fading silhouettes can have a stable centroid.

In two ten-image AuramBliss captures at the 20 FPS cap, the head jumped 21.38 and 22.15 px at source changes on `7677641`, versus 1.71 and 1.07 px with shadow interpolation. The arm range fell from 25–26 px to 3 px. At the faster 15 FPS strafe, the arm still moved 4–8 px and thin outlines remained around the book and feet. These are pre-swap images, not panel measurements.

At 640×360, both quality tiers reduced incorrect shadow pixels from 7,843 to 0 during the straight strafe and from 12,048 to 2,074 during the jumping turn. At 1280×720 on an M4 Max, enabling the player sample added about 0.04–0.08 ms per draw across the two scenes and tiers (median of three run medians). This excludes pair preparation and compares the same shader with and without a valid player sample.

### Close terrain

`quick` and `full` also orbit a one-block cube on striped ground and a trunk with overlapping branches against sky. The camera translates on three axes and turns 14° in 66.7 ms. The CPU intersects rays with boxes for both input views and five withheld poses. Only the real pair goes to the shader. This isolates geometry at 15 real FPS from the latency scheduler, TAA, motion blur and other game effects. Run both directions at widths 320, 640 and 1280. `block.rgba` and `tree.rgba` contain bottom-up RGBA8 pairs in order: full, light, bare (no prepared motion field), then forward and reverse, then phases 1/6 through 5/6, each synthesized image followed by its reference.

`extra` and `missing` count pixels on the wrong side of the foreground mask. `halo` counts smaller red leaks into the background (15 to 112 of 255). The test rejects more than 0.3% extra wood or 0.8% missing wood, and limits tree halos to three image widths across five poses. On the cube it rejects more than 0.4% silhouette error, three image widths of outline error or 0.1% ground error. The ground check counts blue errors over 48 in the lower outer eighths. All percentages use the five full images per direction and mode as the denominator.

On an M4 Max at 640×360, swapping only `warp.frag` from `v1.0.8` into the same test caused both checks to fail. Across both directions on the full path (2,304,000 pixels per scene), cube silhouette errors fell from 38,798 to 3,095 and outline errors from 8,148 to 1,740. Extra wood over sky fell from 59,526 to 1,662 pixels, missing wood from 147,534 to 10,115 and halos from 106,394 to 1,785. These are synthetic image errors, not rates measured in the recordings.

`timing` repeats the forward midpoint without readback. At 1280×720 on the same Mac, the median of three run medians for full-quality GPU draws rose from 0.177 to 0.199 ms on the block and from 0.151 to 0.182 ms on the tree. These timings exclude pair preparation and Minecraft. Other GPUs and resolutions need separate checks.

### Shoreline and map

The shoreline fixture gives equal-depth land and water the same 16-pixel motion across 50 ms. A halfway sample must move both stripe edges eight pixels. It also draws a green map over red stripes through the production layer captures using Auram's separate RGB and alpha blend factors. At 0° and ±9°, the green channel gives map coverage. The visible red should match the uncovered fraction of the moving stripes at the mirrored row. A map landmark must rotate while a later HUD marker stays fixed. `timing` runs these draws without readbacks and prints the median available GPU time for each path and angle, excluding ten warmup draws.

At 640×360 on an M4 Max, 1.0.7 missed the stripe edge and left up to 208/255 red error at the map. In 1.0.8 the worst errors were 1/255 at the shore, 1/255 with a fixed heading and 8/255 on turns. The map result also held with AuramCore 1.0.427's `minimap_feather.fsh` and Forge's blend state in a hidden GL context. Across three matched 1280×720 runs per build, the median of per-run draw medians changed by −0.003 to +0.023 ms across six path/angle combinations. This isolates the warp, not gameplay FPS or physical display timing. It does not test waves or unseen terrain.

## Denominators and exclusions

- Every output gets a CSV row. Score spatial errors on all intended times more than 1 ns from both real inputs. RGB MAE is normalized to 0–1. `boundary` measures class edges, `exposed` the newly visible ordinary background previously covered by another class, `portal` the union of source and reference portal, and `hud` an opaque crosshair. Each `Loss` is one minus silhouette IoU; `Trail` counts predicted-only pixels divided by union. Empty regions have no measurement. Each metric includes its count, median, p95, p99 and maximum in `scores.json`. The PNG is the worst combined MAE and silhouette-loss slot, ordered latest real / synthesized / truth.
- Score consecutive displayed intervals including source changes. Match the analytic blue edge at row 82% from bottom within ±46° and 0.36 focal lengths. Exclude expected travel below 0.75 px. `eligible` counts remaining pairs of positions. `uncovered` counts those outside both real view frusta (66° horizontal, 1% vertical guard, perspective adjusted) at either end; their measurable errors are separate. `missed` counts remaining untrackable pairs. The denominator for `step` is eligible minus uncovered minus missed. `handoff` is the subset crossing source IDs. Error is absolute actual-minus-expected travel divided by absolute projected travel. A repeat moves ≤0.2 px; a reversal moves >0.2 px opposite truth. Do not infer low-speed accuracy from an empty denominator. Inspect `pose`, the angular error in degrees, separately from image error.
- The full fixture cycles 45, 72, 90, 53 and 67 real FPS. `interrupted` omits 83.33 ms of arrivals. `reverse` changes angular direction without warning. Motion after an unobserved reversal or outside a source's field of view is uncertain. Keep the errors rather than scoring against the predicted pose.

For an isolated in-game input control, use FlowReplay at 20 real FPS, 120 target, `fov 110`, `freeze true`, `dump anyhold`, `freeze false`, `flick 80 spancontrol`, `flick -80 spanreverse`, `flick 80 spanlate`, `flick -80 none` during a 10-second recording. `python3 tools/aim.py <disposable-root>` checks the 350 ms after each flick for movement before a new render, overshoot outside the real camera range, reversals and the largest angular step. The forced render pause is 85 ms. Image readbacks perturb timing; use `none` for a timing-only proxy. For a spin use `pan 20 1000 -8`, `dump spanfast` and `python3 tools/turns.py <disposable-root>/minecraft spanfast` with the effective FOV and pitch. Multiple walls or a portal in the crop can confuse the single-edge tracker. Review all images.

`screenshot spin` invokes the same save path as F2 and independently captures six window back buffers before swap. The screenshot checker requires an exact RGB match at the same size. With generation disabled, expect Minecraft's normal screenshot instead, not necessarily a match to the next swap.

For the [1.0.7 camera and F2 regression](QA-1.0.7.md), use `tools/camera.replay` instead of `tools/compare.replay` in the isolated run below. Replace `spin` in the screenshot check with `slow slow2 slow3 fast fast2 fast3 variable restored`.

## Capped rendering on a high-refresh display

Run `./gradlew test --tests '*CadenceTest'` for the deterministic 60 FPS producer test. Its simulated driver requires the image 350 µs before refresh and adds up to 500 µs of jitter at wake and return. After warmup, every refresh for one second must advance the camera, including 180 intermediate poses at 240 Hz. This tests scheduling, not GPU capacity or physical presentation.

For a game A/B, use the isolated runner below with `--max-fps 60 --size 1920x982`. Before launch, run `sed 's/^wait 57$/wait 90/' tools/landmark.txt > "$out/refresh.txt"` and pass `--lifecycle "$out/refresh.txt"`. For a reduced GLA client omit `--full` and add `--mod "$AURAM_MODS/gla-1.0.1.jar" --mod "$AURAM_MODS/auramphoton-compat-0.1.0-dh333.jar"`. In the second terminal use:

```sh
python3 tools/replay.py "$out/game" tools/refresh.replay
python3 tools/evaluate.py "$out/game"
python3 tools/feedback.py --start 3 "$out/game/minecraft/logs"/auramflow-*.json
python3 tools/landmark.py "$out/game/minecraft" spanrefresh
```

Use a 240 Hz display. Compare the last seven seconds of each export in order: VSync pan, unsynced pan, VSync pan with strafe. Exclude the short 90°/s marker capture from timing. Check the pillar moves through source handoffs, not just that swaps increase. Pose age is CPU swap return minus the interpolated view timestamp, not input-to-photon latency. A 60 FPS cap is a ceiling; report actual production alongside the R/G split.

December 19, 2026: the reduced M4 Max / GLA 1.0.1 client was under variable load. For a same-client control, a temporary QA jar alternated the `b0858de` and revised clocks in old/new/new/old order, keeping both updated on each swap. Both runs used VSync for all three pans. Blocks were 1 s and 0.5 s respectively; exclude the first 100 ms and last 10 ms of each block. Across 17.5 s per clock, production averaged 45.6 vs 45.9 FPS. Non-hold submissions went from 145.6 to 149.5 FPS and intervals longer than 6.25 ms fell from 29.8% to 25.4%. Median pose age fell from 44.4 to 40.3 ms, but p95 rose from 79.1 to 82.9 ms. This was a modest improvement under contention, not evidence of sustained 240 Hz scanout.

The final production jar's seven-second VSync pan reached 216.8 FPS (52.3r + 164.5g, 53.3 produced/s), with 4.19/7.37/13.64 ms swap intervals and 29.88/39.47/48.42 ms pose age (p50/95/99). All nine pillar steps advanced across four source handoffs. The VSync strafe under heavier load only reached 105.7 FPS (43.3 produced/s); median swap time alone was 5.43 ms against a 4.17 ms period. In an earlier overloaded pan at 22.7 produced/s, the marker held at an endpoint waiting for the next real view. The presenter does not predict past that endpoint or count those holds as generated frames.

## Isolated game replay

Use the pack's macOS runner from a terminal in AuramFlow. Set `PACK` to an Auram checkout with pack assets, `LIVE` to the Prism instance root (read-only inputs), `PRISM` to the PrismLauncher data directory, `WORLD` to a **throwaway** ShaderLab template and `JAVA_HOME` to JDK 17. The scripts replace blocks and teleport the test player. Never run them in a personal world. Keep the runner's focus isolation and mute enabled. See the pack's `tools/aurambliss-qa` instructions for setup.

```sh
export AURAM_MODS="$PACK/minecraft/mods"
./gradlew test build reobfQaJar
out=$(mktemp -d)
version=$(sed -n 's/^modVersion=//p' gradle.properties)
python3 "$PACK/tools/aurambliss-qa/build_probe.py" "$LIVE" "$out/probe.jar"
installed=$(basename "$PACK"/minecraft/mods/AuramFlow-*.jar)
cp "build/libs/AuramFlow-$version.jar" "$out/$installed"
cp "build/qa/FlowReplay-$version.jar" "$out/FlowReplay.jar"
echo "$out"
python3 "$PACK/tools/aurambliss-qa/run.py" "$PACK" "$WORLD" \
  --prism "$PRISM" --installer "$LIVE/forge-1.20.1-47.4.10-installer.jar" \
  --java "$JAVA_HOME/bin/java" --work "$out/game" --full --no-dh --near-distance 4 \
  --heap 20g --seconds 3 --timeout 900 --max-fps 120 --command-gap 0.65 --size 854x480 \
  --probe "$out/probe.jar" --lifecycle "$PWD/tools/hand-portal.txt" \
  --shader "$PACK/minecraft/shaderpacks/AuramBliss" --options "$LIVE/minecraft/shaderpacks/AuramBliss.txt" \
  --mod "$out/$installed" --mod "$out/FlowReplay.jar"
```

In a second terminal here set `out` to the printed path. Start the controller once `$out/game/console.log` appears, **before** world entry. Wait for the runner to finish before analyzing. Use a new directory per run. To compare builds, substitute the desired production jar in the first `cp`, keeping the same destination name. The runner overlays exact filenames. A different name would load two copies. Use the same replay jar across runs.

```sh
python3 tools/replay.py "$out/game" tools/compare.replay
python3 tools/evaluate.py "$out/game"
python3 tools/aim.py "$out/game"
python3 tools/screenshots.py "$out/game/minecraft" spin
python3 tools/turns.py "$out/game/minecraft" spanfast spanfast2 spanfast3 spanfast4 --pitch 5
```

`pan` uses elapsed time, degrees per second and starting yaw, unlike the per-render `sweep`. The time window runs strictly between the pan and next acknowledged command's source IDs, skipping the first 0.5 s. Exclude dumps, menu changes and startup. For each interval of length *dt*, count `max(0, round(dt × Hz) - 1)` gap slots. Useful coverage is non-hold intervals divided by the larger of (intervals + gaps) and rounded elapsed refreshes. A short interval cannot cancel a long one. This is a swap-return proxy, not measured scanout. `source` uses ID progression; `first` is submit to first use of a new ID; `age` includes reuse. Timing fields cover only the intersection with the 10-second export. Missing or zero GPU samples are unavailable. Use source IDs from `FLOW_OK` to bound `tools/timeline.py` for the frozen period.

For separate functional captures, pair `hand-portal.txt` with `surfaces.replay`, `crossing.txt` with `crossing.replay`, and `lifecycle.txt` with `lifecycle.replay`. Use `snow.txt` with `snow.replay` in snowy weather. To force the snow branch in a warm cached climate for this fixture only, point `--shader` at a **disposable copy** of AuramBliss and return `vec2(0.0, weather.field.w)` from `auramPrecipitationAmounts` in its `shaders/lib/auram_rain.glsl`. Do not ship that override. Inspect the class masks before choosing crops. At 1708×960 the sample checks are:

```sh
python3 tools/surfaces.py "$hands" blade spanstrike
python3 tools/surfaces.py "$hands" portal spanportal
python3 tools/layers.py "$hands" spanmap 1552 156 120
python3 tools/scene.py "$crossing" spancow --crop 560 409 1100 569
python3 tools/scene.py "$crossing" spancow2 --crop 414 32 615 354
python3 tools/scene.py "$crossing" spanrain --crop 95 10 395 388
python3 tools/scene.py "$snow" spansnow --crop 400 48 1230 366
python3 tools/contact.py "$hands" "$crossing" "$out/layers.webp" --snow "$snow"
```

Here `hands`, `crossing` and `snow` are each run's `game/minecraft` directory. Repeat across all spans, including `spanheld`, `spanportalheld`, `spanoff`, `spanrainoff` and `spansnowoff` with `--held`. The contact sheet selects the longest contiguous group sharing one real ID per span, not a timing sample. See [the candidate report](QA-1.0.5.md) for results and limits.
