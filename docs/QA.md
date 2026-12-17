# AuramFlow 1.0.0: measurements and QA

## What to check first

Use **Options → Video Settings → AuramFlow**. Keep the Minecraft cap, monitor, shader settings, route and resolution fixed. On **Overview**, compare **A/B: real only** with **Balanced**, then try **Low latency** for fast turns and **Quality** for steady movement. Apply each change. A/B leaves the shared-context setup in place; to compare against the original context, restart with `-Dauramflow.disable=true` instead.

1. Turn slowly past a high-contrast vertical edge. Reverse direction quickly, then stop. Compare edge motion and how soon the camera settles. Stand still to check that the counter doesn't keep inventing frames.
2. Strafe past a fence, fire, water and a moving mob with an enchanted item in hand. Compare **Motion → Object motion** on and off. Check the exposed background, not just the moving foreground. Try the material, motion, confidence and layer inspection views, then return to Normal for timings.
3. Cross north with a waypoint on the minimap. Open and close the pause menu and Adapt book, then quickly move between item tooltips. Look for doubled text, an old hover state, a jumping arrow or input that no longer matches the visible control.
4. For each pass, use **Diagnostics → Record 10 seconds → Apply**, close settings immediately and repeat the motion. Send both `minecraft/logs/auramflow-*.json` files, the scene, display mode/refresh, shader settings, which pass felt better and a clip if possible. Normal game screenshots capture real renders, not necessarily an intermediate image.

## Measurements

December 17, 2026. Apple M4 Max, macOS 27.2.1, 120 Hz, Java 17, Minecraft 1.20.1, Forge 47.4.10, Embeddium 0.3.31 and Oculus 1.8.0. GLA 1.0.1 reported GL 4.6.0 Metal 91.7. AuramBliss used the pack's 0.85 TAA upscaling and motion blur at 0.4. The isolated ShaderLab copies used 4 near chunks, a 120 FPS game cap unless noted, and a hidden game window with internal focus simulated. No visible-window latency, VRR or physical scanout measurements were made.

Numbers come from `python3 tools/feedback.py --start 3 <logs>` on ten-second captures. Each row covers about seven seconds after leaving settings. **R** and **G** count successful distinct real and synthesized world swap submissions per second. **Out** excludes repeats. Rates round independently. Timing columns are **p50 / p95 / p99 in ms**. Interval is between swap returns. Real latency is from entry to game rendering until that real frame's swap returns, not input-to-photon time. GPU is the latest nonzero asynchronous synthesis timer sample at each swap. Samples can repeat and do not measure total GPU cost. **Events** are counts of repeats / drops / late frames. No failed presents were recorded in these windows. Timing runs exclude image readback.

### Full pack before swap-backlog tuning, 1400 × 800

612 jars including both test probes, AuramCore 1.0.423, FTB Chunks 2001.3.6, Neo-Voxy 0.4.84-beta.1 and OpticsPortals 0.1.20. Creative mode facing a fence, pillars, a cow, campfires, lava, glass, water and a lit Nether portal. Each pass began at −35° and advanced 0.22° per real render. The last pass requested a 50 Hz source cadence. The others had no artificial delay. VSync was off except for the last row.

| Pass | R | G | Out | Interval | Real latency | GPU | Events |
| --- | ---: | ---: | ---: | --- | --- | --- | --- |
| A/B 1 | 43.0 | 0 | 43.0 | 20.50/27.61/81.48 | 18.08/22.47/74.91 | n/a | 0/0/0 |
| Balanced 1 | 46.6 | 72.1 | 118.7 | 8.38/11.14/14.15 | 23.71/27.79/32.75 | 0.37/1.89/3.23 | 0/0/0 |
| Quality | 52.7 | 63.8 | 116.5 | 8.45/12.21/14.52 | 32.38/36.07/39.25 | 0.35/0.51/1.05 | 0/0/0 |
| Performance | 51.2 | 65.9 | 117.1 | 8.35/11.74/14.58 | 21.61/27.32/29.07 | 0.37/2.12/3.32 | 7/0/0 |
| Balanced 2 | 33.4 | 37.6 | 71.0 | 8.68/39.78/58.38 | 25.28/41.54/51.98 | 0.46/1.59/3.64 | 0/0/1 |
| A/B 2 | 48.4 | 0 | 48.4 | 19.61/24.72/28.07 | 18.17/20.18/23.18 | n/a | 0/0/0 |
| Balanced, VSync | 43.5 | 73.8 | 117.3 | 8.31/11.61/15.18 | 24.33/29.16/41.60 | 0.41/1.32/3.22 | 0/0/1 |

Balanced 1 added 5.63 ms of median real render-to-swap time versus A/B 1. Quality added 14.30 ms. The second Balanced pass was 15 real FPS below A/B 2 and had visible gaps in the timeline: 77 swaps below the floor and 13 cooling down. Rates varied even between A/B passes. These short sequential tests cannot isolate how much of that difference came from generation versus changing game load. The high combined count doesn't mean input response improved.

### Release candidate with Forge early window and VSync

The final 612-jar run used the same 1400 × 800 scene and 0.22° pan, a 50 Hz source request in **every** pass, Forge early window enabled, VSync on and a 120 Hz display. The source request limits the replay but cannot force a busy game to reach 50 FPS. The shared renderer opened on its first attempt and AuramBliss supplied motion data. A later NSGL 65543 message accompanied Living Horizon's separate fallback, also seen without AuramFlow. Both world checkpoints reported GL error 0. The client closed normally without taking OS focus.

| Pass | Produced | R | G | Out | Interval | Real latency | GPU | Events |
| --- | ---: | ---: | ---: | ---: | --- | --- | --- | --- |
| A/B | 36.2 | 36.2 | 0.0 | 36.2 | 26.97/37.29/44.56 | 22.57/30.02/33.13 | n/a | 0/0/0 |
| Balanced 1 | 43.3 | 43.3 | 71.7 | 115.0 | 8.39/12.62/17.90 | 23.12/28.49/32.41 | 0.41/1.68/2.77 | 0/0/0 |
| Low latency | 50.0 | 50.0 | 49.7 | 99.6 | 9.01/17.38/21.93 | 16.13/18.83/21.94 | 0.25/0.64/0.78 | 0/0/0 |
| Balanced 2 | 45.6 | 45.6 | 69.7 | 115.3 | 8.41/12.61/20.52 | 21.75/30.07/37.02 | 0.41/2.23/3.14 | 1/0/1 |

Balanced held a median interval near 8.4 ms, but its slowest 1% of intervals reached 18–21 ms or more. Low latency allowed one fill instead of two, with a lower median render-to-swap time and fewer unique swaps. Real production varied across the four consecutive passes. Do not interpret the higher real rate in later passes as a benefit of generation.

In a separate 0.55° turn, the tracked pillar moved from x=777 on real 4659 through 776 and 775 at +7.23 and +15.43 ms to 772 on real 4660 at +32.44 ms. Both generated frames kept the crosshair ink and hotbar fixed as the map rotated. After the preset changes, real 7906 at x=736 had two intermediate samples at 734 and 733 before real 7907 at 731. These captures include readback and are not part of the timing table.

### Controlled rates and saturation

The reduced fixture used Embeddium, Oculus, GLA, AuramPhoton compatibility, AuramFlow and two QA probes without the full mod or HUD load. At 1708 × 960 and VSync off the replay delayed only the test render loop to request 50, 60 or 80 renders/s and turned 0.55° per render from −26°. The last three rows used 3456 × 1944 without an artificial delay, turning 0.22° per render from −35°. Produced counts newly rendered frames per second. It can differ from R because of drops and frames already in flight at sample boundaries.

| Pass | Produced | R | G | Out | Interval | Real latency | GPU | Events |
| --- | ---: | ---: | ---: | ---: | --- | --- | --- | --- |
| 50 A/B | 50.0 | 50.0 | 0.0 | 50.0 | 20.09/30.03/34.88 | 9.45/12.62/15.22 | n/a | 0/0/0 |
| 50 Balanced | 49.9 | 49.8 | 67.3 | 117.1 | 8.33/15.06/19.54 | 10.22/13.73/16.28 | 0.36/0.64/0.73 | 0/1/0 |
| 50 Quality | 50.0 | 50.0 | 35.2 | 85.3 | 9.99/23.50/28.95 | 15.22/24.63/28.47 | 4.14/6.02/8.46 | 0/0/0 |
| 60 A/B | 59.9 | 59.9 | 0.0 | 59.9 | 16.64/20.56/26.68 | 9.19/14.11/16.14 | n/a | 0/0/0 |
| 60 Balanced | 59.9 | 59.8 | 58.3 | 118.1 | 8.35/13.61/16.30 | 10.37/15.99/17.96 | 0.43/0.84/1.40 | 0/0/0 |
| 60 Quality | 60.0 | 60.0 | 29.9 | 89.9 | 10.34/19.50/22.04 | 13.24/22.53/25.36 | 5.00/9.31/9.31 | 0/1/0 |
| 80 A/B | 79.7 | 79.7 | 0.0 | 79.7 | 12.49/15.71/17.67 | 9.22/11.85/14.51 | n/a | 0/0/0 |
| 80 Balanced | 79.8 | 79.8 | 38.8 | 118.6 | 8.35/13.18/15.47 | 9.54/14.63/18.65 | 0.45/1.17/1.68 | 0/1/0 |
| 80 Quality | 79.8 | 78.7 | 29.0 | 107.7 | 9.16/14.99/17.25 | 10.84/17.32/20.02 | 3.69/6.32/6.32 | 0/8/0 |
| High res A/B | 57.2 | 57.2 | 0.0 | 57.2 | 15.76/29.26/53.26 | 14.91/22.62/46.92 | n/a | 0/0/0 |
| High res Balanced | 56.1 | 56.2 | 26.5 | 82.7 | 10.95/25.66/38.58 | 23.14/40.46/51.16 | 1.41/4.56/5.50 | 0/0/4 |
| High res Performance | 41.9 | 41.8 | 11.0 | 52.8 | 15.75/50.72/75.29 | 21.71/61.38/73.70 | 0.99/2.49/4.13 | 0/1/8 |

Balanced maintained real production within 0.1 FPS of the three rate-limited baselines. The latency proxy rose by 0.77, 1.18 and 0.32 ms at the median. Quality spent more time in reduced work or rest and lost more presentation slots. In the Quality pixel trace, real 11477 at x=794 was followed by samples at x=792 and 789.5 before real 11478 at x=788. Both intermediate steps used the known second render (phases −0.749 and −0.319).

At high resolution an earlier build picked up real frames promptly but blocked inside swaps. Balanced submitted 45.3R versus 54.5R for A/B, and its p99 real latency reached 100.39 ms. The final governor also observes completed real swaps. Repeated overruns suspend snapshot capture and use the real-only path for the configured recovery time. The rerun recorded 124 such swaps in Balanced and 165 in Performance. Balanced lost 1.0 real FPS versus A/B in this run; Performance lost 15.4 and even its combined rate trailed A/B. Changing system load can dominate these short windows. Prefer real-only if a saturated scene feels worse; Performance means less synthesis work, not guaranteed higher throughput.

### Native macOS OpenGL

In the reduced fixture without GLA, GL 4.1 Metal 91.7 and 1:1 rendering, VSync on at 1280 × 720 with a 75 cap produced 50.0 real frames/s and presented **48.8R + 24.1G = 72.9**. Interval 13.42/18.86/27.71, real latency 14.02/22.34/26.66, GPU 0.32/1.59/2.65, events 0/9/13. A separate fixture was starting during this run. After resize to 1360 × 780 with VSync off, cap 120 and Flow target 60, the fast native path passed **110.7R + 0G** without drops. Reset restored Auto.

## Pixel and lifecycle checks

- The QA-only recorder copied the original window back buffer before swap and correlated it with return timestamps. In the full pack, the red pillar moved from x=762 on real 3714 to 760 and 759 at +7.67 and +15.81 ms, then 757 on real 3715 at +23.34 ms. Map rotation relative to the first capture was about 0°, 0.15°, 0.30° and 0.50°. The crosshair and hotbar probes stayed fixed during generated steps. See the [replay instructions](../README.md#reproduce-a-capture).
- Inspected rapid and slow turns, lateral fence motion, a moving cow, hand and glint boundaries, smoke, flames, glass, lava, water and portal surfaces. A thin displaced sword outline prompted a wider protected-edge test. Held pixels can still show a narrow seam, and prediction can overshoot a reversal. Unreliable surfaces favor a real sample over stretching into a hole. Local object matching is not per-entity animation data.
- Captured pause transitions, book movement, rotating map layers and changing tooltips. Eight generated tooltip crops matched their corresponding latest real content. UI-only swaps don't count as generated worlds. Exercised Embeddium controls, Undo, Apply, preset persistence across restart, reset, diagnostic views and ten-second export. The hidden fixture can open the extension pages alone when no fullscreen modes are enumerated.
- Repeated shader and resource reload, GUI scale change, Overworld → Nether → Overworld, disconnect and rejoin with AuramBliss still active and GL error 0 at the checkpoints. Also exercised internal focus changes, repeated toggles, resize and the JVM recovery switch. The OS focus audit recorded zero fixture activations. In the earlier GLA run without Forge's early window the first shared-context request failed with NSGL 65543; the 3.2 core retry succeeded and the motion export was active.

## Hardware and scenes still to test

The pack's offline desktop shader audit linked 821 graphics and 24 compute programs across 11 AMD, Intel and NVIDIA permutations. The three AuramFlow fragment programs also linked against the common GLSL 150 vertex stage. These are compiler checks, **not** desktop driver or presentation tests.

| Physical setup | Next checks |
| --- | --- |
| AMD Radeon RX and integrated Radeon, Windows | Repeat at 1080p and GPU-bound 1440p, VSync on/off and FreeSync. Compare frame tails and recovery after load. |
| Intel Xe integrated and Arc, Windows | Check shared-context startup, texture precision, depth edges, driver errors and low-memory behavior across resize. |
| NVIDIA GTX and RTX, Windows | Compare windowed/fullscreen with fixed refresh and G-SYNC, fast turns and monitor changes. Check for stale frames on refocus. |
| Apple Silicon, GLA and native GL | Play in a visible Retina window at 1:1 and 0.85, switch between 60 and 120 Hz, change DPI, minimize, restore and test actual mouse/gamepad response. |

On each machine repeat the A/B route with a populated Voxy horizon, linked Optics portals and moving ships or structures. The isolated platform and vanilla portal exercise do not establish distant seam quality, linked portal correctness or ship motion quality. Check that startup, real-only mode and close work before comparing long sessions. Report the actual renderer, display, logs and any scene-specific artifacts, even if the counter looks good.
