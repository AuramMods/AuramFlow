# AuramFlow 1.0.1: low render rates and changing refresh targets

## Try it in Auram

Use **Options → Video Settings → AuramFlow → Overview**. Set **Target FPS → Display Hz**, **Preset → Performance** and **Apply**. Leave VSync on. **Effective** should show your display rate during assisted rendering. Compare the same route with **A/B: real only** on, then turn it off and try **Quality**. You shouldn't need to retune when you enter a slower dimension.

Turn past a post, reverse direction, then stop in rain. Look for a jump at the end of each turn, double drops, slipping text and a delayed response when starting to move again. **Diagnostics → Record 10 seconds → Apply** records swap timings. Close options right away and send both `minecraft/logs/auramflow-*.json` files with your display refresh, shader settings and the part of the route that looked wrong.

## What changed

With 1.0.0, a 15 FPS floor, four fills and the old Quality timing, a 15R pan produced only 1.3G. At 27R with the camera still, rain produced 0G. The minimum, age, fill count and delay could each end generation early. Version 1.0.1 schedules against display time rather than those limits. It also checks for changing world pixels when the camera is still.

An initial stationary implementation spread the motion across the previous render interval. When a 10 ms interval preceded a 90 ms one, it ran out of intermediate images. At 20R the 99th percentile interval reached 77.26 ms. The corrected scheduler smooths the estimate and tapers the last part of the blend until the next arrival or a timeout. In the repeat run the 99th percentile fell to 12.78 ms. This costs latency: the real endpoint of a stationary pair can appear about one render later. The HUD uses the newer snapshot during the blend.

## How to read the tests

December 17, 2026. Apple M4 Max, macOS 27.2.1, 120 Hz display, Java 17, Minecraft 1.20.1, Forge 47.4.10, Embeddium 0.3.31 and Oculus 1.8.0. Disposable ShaderLab clients used the Forge early window, 1920 × 1200, four near chunks, a 120 FPS Minecraft limit, AuramBliss TAA at 0.85 and motion blur at 0.4. The test window stayed hidden with simulated game focus. No live world or visible display timing was used.

Each row covers seconds 3–10 of an in-game capture, analyzed with `python3 tools/feedback.py --start 3`. The rates are real renders produced per second, distinct real swaps (R), generated world swaps (G) and total R + G, rounded independently. Times are p50/p95/p99 in ms. Interval is time between swap returns. Real latency is render entry to swap return, not input to photons. GPU is the latest asynchronous synthesis sample at each swap, which can repeat and excludes other GPU work. Late counts are per capture window. These windows recorded no repeats, drops or failed swaps. Image captures ran separately.

## 120 Hz with VSync

Reduced client, native macOS OpenGL 4.1 Metal 91.7, revision `0ee71b2`. The replay requested either a constant rate or a 45–90 FPS wave over about 2.2 seconds. The variable pan moves 0.25° per render, the slow-source pans 0.55°. The scene includes rain, smoke, a fence, colored pillars, glass and water.

| Pass | Produced | R | G | Total | Interval | Real latency | GPU | Late |
| --- | ---: | ---: | ---: | ---: | --- | --- | --- | ---: |
| Still, Performance | 20.0 | 20.0 | 99.6 | 119.6 | 8.34/10.81/12.78 | 63.94/88.10/92.80 | 0.62/0.66/0.68 | 0 |
| Still, Quality | 26.9 | 26.9 | 92.7 | 119.6 | 8.35/10.61/12.23 | 51.30/59.26/74.17 | 0.64/0.70/0.79 | 0 |
| Variable still, Balanced | 66.2 | 66.3 | 53.0 | 119.4 | 8.35/10.42/11.53 | 26.76/38.15/44.61 | 0.37/0.87/1.06 | 1 |
| Variable pan, real only | 66.3 | 66.3 | 0 | 66.3 | 13.80/22.73/25.51 | 3.06/4.97/7.60 | n/a | 0 |
| Variable pan, Balanced | 66.4 | 66.4 | 53.2 | 119.6 | 8.35/11.76/13.01 | 11.62/17.74/21.40 | 0.52/1.84/2.70 | 0 |
| Variable pan, Performance | 66.5 | 66.5 | 53.5 | 119.9 | 8.29/12.35/13.65 | 11.83/18.48/20.23 | 0.38/0.90/1.22 | 0 |
| Pan, Performance | 19.9 | 20.0 | 99.8 | 119.9 | 8.26/11.43/12.60 | 14.24/20.42/21.82 | 0.58/0.63/0.75 | 0 |
| Pan, Balanced | 15.0 | 15.0 | 105.0 | 120.0 | 8.33/10.20/10.77 | 17.45/19.69/25.52 | 0.34/0.74/1.01 | 0 |

The paced variable pan kept about the same real throughput, but Balanced added 8.56 ms to median real render-to-swap time. Artificially spacing renders leaves GPU headroom. It does not model a laptop that needs the entire GPU for each of its 20 renders per second.

### Standing still with CameraOverhaul

The full pack exposed a case the first rain test missed. With the player's aim and eye position fixed, CameraOverhaul still moved the view by a median 0.14 pixels per render. AuramFlow kept switching to turn prediction. In a reduced client with the pack's camera settings and a moving cow, Performance delivered 97.2 swaps/s and Quality 100.9 at 20 real FPS. Both failed the stationary image check.

AuramFlow now treats less than one pixel of drift as idle only when aim and eye position stay fixed. In the repeat run, Performance delivered 99.7G / 20.0R and Quality 100.0G / 20.0R. Both image sequences progressed between real endpoints. The 99th percentile swap interval fell from 25.96 to 13.10 ms in Performance and from 24.04 to 12.40 ms in Quality. The tradeoff is about 66 ms median render-to-swap time while standing still. The QA limiter now checks its deadline again after early wakeups. That change only affects the replay mod.

## 360 FPS target with VSync off

Same reduced client and physical **120 Hz** panel. These are software submissions with a manual 360 target, not proof of 360 Hz scanout. The presenter now sleeps for 65% of the remaining wait when more than a millisecond remains, then checks the deadline again. It still sleeps through the last millisecond. A single long sleep often woke late. The earlier Performance run delivered 331.9 swaps/s with a 6.07 ms p95 interval. The repeat reached 346.6 with a 4.77 ms p95. The replay limiter also changed, so these runs don't isolate the effect of the sleep change.

| Pass | Produced | R | G | Total | Interval | Real latency | GPU | Late |
| --- | ---: | ---: | ---: | ---: | --- | --- | --- | ---: |
| Variable pan, real only | 68.7 | 68.7 | 0 | 68.7 | 13.05/22.23/24.53 | 3.31/5.43/8.29 | n/a | 0 |
| Variable pan, Performance | 68.7 | 68.7 | 277.8 | 346.6 | 2.81/4.77/8.08 | 9.75/12.85/15.07 | 0.26/0.59/0.67 | 2 |
| Variable pan, Balanced | 68.7 | 68.7 | 277.5 | 346.2 | 2.80/5.07/8.33 | 11.43/14.22/15.82 | 0.43/0.53/0.99 | 1 |
| Variable pan, Quality | 68.6 | 68.8 | 276.7 | 345.5 | 2.82/5.01/8.22 | 21.47/29.75/31.91 | 0.45/0.58/0.80 | 5 |
| Pan, Performance | 20.0 | 20.0 | 327.1 | 347.1 | 2.79/5.37/7.85 | 11.63/16.40/18.00 | 0.34/0.60/0.62 | 2 |

The 360 target edge check passed on Balanced and Quality. Performance predicted x=793.16 just before the next real edge at x=793.17, failing strict monotonicity. After resetting to Display Hz and enabling VSync, the same client delivered 120.0 swaps/s in stationary rain at 19.9R. A 15R Balanced turn showed seven distinct intermediate positions in 67.08 ms.

## Full pack with VSync

Earlier run on `6a2fb17`, 612 jars including the probes, AuramCore 1.0.423 and GLA 1.0.1 reporting OpenGL 4.6.0 Metal 91.7. The first two passes requested 20 FPS in the replay. The pack did not hold that exact rate. The last three had no artificial delay and panned 0.32° per render. The pack rejected the weather command, so these are not rain measurements.

| Pass | Produced | R | G | Total | Interval | Real latency | GPU | Late |
| --- | ---: | ---: | ---: | ---: | --- | --- | --- | ---: |
| Paced, real only | 28.7 | 28.7 | 0 | 28.7 | 33.45/49.23/63.24 | 26.23/39.35/55.23 | n/a | 0 |
| Paced, Balanced | 25.2 | 25.2 | 92.8 | 118.0 | 8.38/12.41/17.82 | 41.11/53.47/60.23 | 0.47/0.73/4.56 | 0 |
| Real only | 29.8 | 29.8 | 0 | 29.8 | 28.95/68.65/83.96 | 23.41/39.70/60.29 | n/a | 0 |
| Performance | 47.4 | 47.4 | 71.2 | 118.6 | 8.41/13.00/15.56 | 23.97/29.76/35.42 | 0.28/2.52/3.75 | 0 |
| Balanced | 33.5 | 33.3 | 79.7 | 113.0 | 8.43/14.91/19.31 | 32.73/51.42/72.03 | 0.47/2.60/4.33 | 0 |

The paced Balanced run produced 3.5 fewer real frames per second and added 14.88 ms median real latency versus real only. The unpaced runs varied substantially. Do not attribute the higher real rates to frame generation. The full pack reported GL error 0 at both world checkpoints. Living Horizon logged its own NSGL context fallback during startup.

## Pixel checks and limits

- At 20R, the red edge moved from x=900.09 on real 10159 through 898.85, 897.64, 896.12, 895.22 and 894.00 to 892.73 on real 10160. At rest, 9,719 changing pixels in the rain crop progressed 17%, 33%, 51%, 67% and 84% between two real images. This verifies different images, not physically correct rain trajectories. Performance can show two faint drops instead of one moving drop.
- The full-pack Balanced edge crossed 885.40, 883.43, 881.54 and 877.49 in 24.63 ms. At a 360 target the reduced client's Balanced pass had six distinct intermediate positions. The strict monotonic edge check caught a 0.61 px correction on the Performance pass and 0.08 px at 15R on Balanced. Prediction can overshoot, especially on direction changes. These were not duplicate images.
- Exercised Embeddium preset changes, the 360 target, Undo, Apply, reset to Display Hz and ten-second export. See the [capture procedure](../README.md#reproduce-a-capture) and [earlier lifecycle and hardware checklist](QA.md#hardware-and-scenes-still-to-test).
- Still needed: a physical 360 Hz monitor with VSync, VRR and monitor changes, AMD, Intel and NVIDIA drivers, slower Apple GPUs and a visible Atum run. Check real throughput and latency alongside G. Display rate is a target, not a guarantee.
