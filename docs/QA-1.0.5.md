# AuramFlow 1.0.5: display-rate motion QA

**Ready for hands-on comparison, not a claim of locked 360 Hz.** The old fast-turn jump is much smaller on visible landmarks. Moving foregrounds now have independent evidence. Thin objects, hidden scenery and unobserved direction changes still cause errors. [Reproduce the tests](Reference.md) or [start with the player card](#player-card).

## What to compare

Use Minecraft 1.20.1, Forge 47.4.10 and Java 17. The tests used Embeddium 0.3.31, Oculus 1.8.0, AuramBliss with TAA, neo-voxy 0.4.84-beta.1 and OpticsPortals 0.1.20. The original production mod was 1.0.4 (`5deb3c8`), not launcher 2083's 1.0.3. The three-stage checkpoint was `2320b7e`. The integrated solver and layers were `b6bb18f`, with replay tools at `09f2ec9`. The pack shader for the first two runs was `64e91d4c`; the full path used `a7f08a61` with optional weather export. Native A/B in each run uses the same shader and settings as its assisted pass. This is not a binary-identical shader across releases.

## Presentation timing

Apple M4 Max, GLA 1.0.1 (GL 4.6 Metal), hidden 854×480 window, 1708×960 back buffer, 110° FOV, Balanced. AuramBliss scale .60, TAA upscaling and motion blur on, strength .5. The 120 Hz runs used VSync. The **360 target is software stress on a 120 Hz panel**, VSync off, game limit set to unlimited. `compare.replay` uses 1000°/s for 20→120 and 30°/s for the other pans. Rates before the arrow are requested schedules, not achieved input rates. The machine often fell short. These are separate short runs, not simultaneous traces or statistical guarantees.

Each row excludes the first half-second and all image dumps. `n` counts swap intervals. `Source` is the rate of new real IDs produced. A new source warped to another pose counts once as G, not R. H includes unconfirmed changes. `Useful` excludes H and counts missed opportunities from long intervals even if a short one follows. [Exact denominator and replay](Reference.md#isolated-game-replay). These are CPU swap returns, not proof of pixel changes or scanout. Compare the image tests separately.

| Requested | Path | Seconds / n | Source | Swaps/s | G / R / H per second | Useful / gaps | Interval p50 / p95 / p99 ms | Median first use / age ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 20→120 | Real only | 3.20 / 64 | 20.0 | 20.0 | 0 / 20.0 / 0 | 16.7% / 319 | 50.14 / 56.52 / 59.75 | .73 / .73 |
| 20→120 | 1.0.4 | 4.23 / 507 | 19.6 | 119.7 | 99.7 / 19.6 / .5 | 98.4% / 6 | 8.35 / 9.19 / 12.42 | 4.29 / 25.69 |
| 20→120 | 1.0.4 + new shader | 4.21 / 505 | 19.7 | 119.9 | 99.7 / 19.7 / .5 | 99.0% / 3 | 8.36 / 10.39 / 11.80 | 6.35 / 26.23 |
| 20→120 | P1–3 | 4.31 / 512 | 20.0 | 118.9 | 118.9 / 0 / 0 | 99.0% / 5 | 8.32 / 10.02 / 12.16 | 6.73 / 28.24 |
| 20→120 | P1–6 | 4.27 / 505 | 19.9 | 118.3 | 118.3 / 0 / 0 | 98.2% / 9 | 8.36 / 10.04 / 12.61 | 7.16 / 28.39 |
| 45–90→120 | Real only | 4.31 / 165 | 38.2 | 38.2 | 0 / 38.2 / 0 | 31.6% / 357 | 25.77 / 31.61 / 34.11 | .65 / .65 |
| 45–90→120 | 1.0.4 | 6.34 / 760 | 44.7 | 119.9 | 74.8 / 44.7 / .5 | 99.5% / 1 | 8.37 / 9.77 / 10.60 | 4.80 / 12.30 |
| 45–90→120 | 1.0.4 + new shader | 6.33 / 758 | 43.9 | 119.7 | 74.9 / 44.1 / .8 | 98.9% / 3 | 8.36 / 10.81 / 12.01 | 5.13 / 12.82 |
| 45–90→120 | P1–3 | 6.19 / 740 | 44.9 | 119.5 | 119.3 / 0 / .2 | 99.5% / 3 | 8.32 / 10.06 / 11.32 | 7.07 / 14.39 |
| 45–90→120 | P1–6 | 6.26 / 746 | 39.4 | 119.1 | 119.1 / 0 / 0 | 99.1% / 7 | 8.32 / 9.90 / 12.05 | 7.44 / 15.53 |
| 55–75→360 | 1.0.4 | 8.16 / 2916 | 56.5 | 357.5 | 294.1 / 56.6 / 6.7 | 97.1% / 31 | 2.79 / 3.66 / 4.01 | 2.30 / 9.14 |
| 55–75→360 | 1.0.4 + new shader | 8.27 / 2832 | 54.2 | 342.3 | 269.4 / 54.2 / 18.7 | 82.9% / 396 | 2.80 / 5.04 / 8.61 | 2.52 / 9.78 |
| 55–75→360 | P1–3 | 8.30 / 2770 | 56.6 | 333.7 | 328.3 / .2 / 5.2 | 88.8% / 302 | 2.82 / 5.28 / 7.05 | 3.25 / 10.71 |
| 55–75→360 | P1–6 | 8.32 / 2884 | 51.7 | 346.7 | 333.9 / .1 / 12.6 | 92.0% / 138 | 2.81 / 3.81 / 6.40 | 3.08 / 11.36 |
| Unlimited→360 | Real only | 5.24 / 296 | 56.4 | 56.4 | 0 / 56.4 / 0 | 15.6% / 1598 | 17.11 / 23.09 / 25.00 | .46 / .46 |
| Unlimited→360 | P1–6 | 5.27 / 1831 | 53.0 | 347.7 | 337.6 / .6 / 9.5 | 93.1% / 81 | 2.79 / 3.77 / 5.88 | 3.19 / 10.99 |

No source IDs were skipped in these windows. At 360 the uncapped source rates (Flow vs real only) were 61.8 vs 60.7 for 1.0.4, 59.0 vs 62.6 for P1–3 and 53.0 vs 56.4 for P1–6. The last cost **6.0%**, above the 3% goal. At 120 the corresponding integrated comparison was 44.7 vs 42.2. The positive deltas show run-to-run noise, not an acceleration of native rendering. Only the integrated variable 120 pan reached 99% useful coverage among the three requested schedules.

For the 2,471 recorded swaps overlapping the integrated 55–75 pan, 96.6% used Lite (vs 67% P1–3 and 0% old). There were 50 not-ready observations, zero discards, drops or swap failures and 204 clock misses. The clock measures lateness against a deadline, not the gap estimate above. Median / p95 / p99 ms: CPU copy .24 / .38 / .46, pair GPU .06 / .12 / .40, synthesis GPU .50 / 1.10 / 1.57, parked 2.30 / 2.88 / 3.38, swap .26 / 1.19 / 3.76. Copy GPU and blit samples were unavailable. GPU fields report recent asynchronous results, not a new query per row. First-use p95 was 5.42 ms, source age p95 / p99 was 40.56 / 141.57 ms. Long returns still matter. Of 3,356 generated rows across the integrated 360 export, 105 had intervals over 4.17 ms. Their median swap took 2.39 ms versus .26 ms across all generated rows. Two experiments learning additional wake/swap lead, with and without a second wait, gave 331.8 and 335.8 swaps/s (86.5% and 87.6% useful) in the scheduled stress pan. Neither change shipped.

Repeating 1.0.4 on the same `a7f08a61` assets as P1–6 yielded 82.9% useful at 360, below the candidate's 92.0%, while the original baseline was above it. Uncapped source rates in that repeat were 55.3 assisted vs 61.8 native. The repeat had 2,439 diagnostic rows with no swap failures or drops. These runs do not isolate a shader cost or establish a consistent cadence win.

In a separate earlier per-render sweep, not the time-based table, the readiness change reduced intervals over 4.17 ms at 360 from 11.95% to 3.44%, with 313 deferrals. At 20→120 in Quality, median first use fell from 22.21 ms to 7.19 ms.

## Camera and input

Before the flick, the integrated frozen window (IDs 1906–1938, 1.65 s) returned 119.7 H/s, no G or R, at 19.4 new sources/s. Intervals were 8.35 / 10.03 / 11.66 ms. With the next render deliberately held for 85 ms, suppressing the late notification left the frozen image unchanged for all ten captures. The first measured turn took 145.30 ms. With correction, the reversal and next flick moved on the first feasible sample at 8.23 and 2.45 ms. Their mean absolute RGB differences from the frozen frame were about 22 and 15 on a 0–255 scale. The no-readback turn took 3.22 ms. Peak yaw error after response through the new source rounded to 0.000° over 22, 22 and 24 swaps. These are processed-event-to-swap proxies, not hardware latency. Three events under a forced stall do not establish the median latency cost in ordinary play.

The 1.0.4 back buffer at 20→120, 110° FOV, 50°/render showed a blue edge at 867, 851, 835, 819, **597**, 551 px. It jumped 222 px between generated images as the source changed. The nominal angular steps were 2.68°, 2.68°, 2.67°, **31.12°**, 4.62° (8.33° expected). With continuous motion, one comparable handoff went 757→697 px, about 8.84° nominal. That span had 8/9 trackable intervals and 20.2% p95 projected error, versus 332.8% in the old example. The tracker assumes nominal FOV; the game's effective projection can differ, the marker can leave the image, and there are several blue walls. These are examples, not a percentile over gameplay.

The four time-based in-game spin dumps with `a7f08a61` gave 3, 0, 9 and 9 tracked intervals out of nine each on 1.0.4 (p95 errors 96.6%, unavailable, 80.0%, 68.5%). P1–6 gave 0, 6, 8 and 9 (unavailable, 69.0%, 106.5%, 100.0%). The fixed nominal step is not elapsed-time truth during readbacks, and the detector can switch walls. These uncontrolled spans do **not** prove smooth motion throughout a turn. Use the deterministic test for projected error and review the flick, rim, and exposed edges in motion on a physical display.

The deterministic 640×360 spin has 98 eligible landmark intervals, 11 outside source coverage. Results on the rest:

| Control | Tracked | Missing | Reverse / repeat | p95 step / handoff error |
| --- | ---: | ---: | ---: | ---: |
| Old angular restriction only | 67 | 20 | 5 / 0 | 350.36% / 145.26% |
| Hold | 69 | 18 | 0 / 52 | 400.42% / 51.50% |
| Direct Auto | 87 | 0 | 0 / 0 | 1.48% / 1.54% |

Outside coverage the direct spin's measurable p95 error was **81.48%**. A pair of real images cannot recover genuinely unseen scenery. No generated pixels go back into history.

At 1280×720 the irregular 45–90 fixture tracked 132/267/403 steps at 120/240/360, with no misses, repeats or reversals. P95 step errors were **16.50 / 22.91 / 33.76%** and handoff errors **18.45 / 35.00 / 54.92%**. The 360 case missed the 25% target. At 640×360 step errors were 34.99 / 53.10 / 31.75% on 132/267/133 valid steps, also with zero misses, repeats or reversals. Quantization matters: the minimum eligible travel is 0.75 pixel. The 330°/s rush at 640 had 163 valid steps, 17.24% p95 and 24.66% at handoff. At 1280 spin and rush step errors were 0.90% and 9.08%.

The 640 reversal with no live input had 7 wrong-way steps of 278, p95 error 51.20%. The 83 ms interruption had 6 repeats of 74 (47 of 240 at 1280). Bounded prediction runs out. In the mixed 360 scene p95 RGB MAE was .0231 / .0177 / .0159 for Predict / Auto / Blend. Reversal counts were 10 / 7 / 4; Predict also lost 7 tracks. These policies differ in latency and intended sample time. Predict adds no deliberate delay, Auto up to one display period, Blend up to a render (16.7 ms at 60, 50 ms at 20). Late aim is separate. The game still has to process the mouse event.

## Independent movement

P95 silhouette loss (1 − intersection over union) at matched Auto delay, 640×360. Smaller is better. `off` keeps the camera but disables object and hand solving. Trail is the fraction of the union occupied only by the prediction. The reference renderer withholds truth until after synthesis.

| Fixture | Withheld | Off | Lite | Full | Full trail | Worst combined slot |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Entity 60→360 | 60 | .2218 | .0643 | .0643 | .0322 | 59 |
| Hand 20→120 | 40 | .4402 | .0797 | .0797 | .0383 | 47 |
| Free particles 60→360 | 60 | .4474 | .4474 | .2259 | .1144 | 59 |
| Rain 60→360 | 60 | .4474 | .2779 | .0982 | .0389 | 47 |
| Snow 20→120 | 40 | .6681 | .4197 | .2021 | .0968 | 5 |

Entity edge MAE fell from .1822 to .0259 and exposed-region MAE from .5588 to .2820. Image matching without identity hints gave .2157 silhouette loss. At 320 wide before identity hints, the original search versus bidirectional search gave .2245→.1835 loss and .1496→.1006 edge MAE. Exposed background median improved .296→.236 but the worst remained .559. Signed structure confidence is separate from the entity path. The game thread considers up to 192 entities and exports at most 32 per render. Crowded or unrecognized geometry can miss this path.

In the 330°/s rush, entity loss fell .2847→.1324, hand .1532→.0176, particles only .6452→.6176. Boundary MAE actually rose .1694→.1728. At 1280 the free-particle loss was .4449. Lite omits the free-particle search, not weather vectors. Thin, nearly transparent or edge-on features are still difficult. The isolated portal's p95 region MAE was .0116 (35 withheld); the opaque crosshair MAE was zero. Inspect the per-scene worst PNGs and `scores.json`, especially reversal slot 65, interruption 59 and mixed 360 slot 169. They show failures that a swap counter misses.

### Game captures

![First and last outputs sharing one source, off and on, with amplified differences for cow, sword, smoke, rain and snow](layers-1.0.5.webp)

Each triplet uses a single real ID. The difference is amplified 6×. Off/on are separate action windows, not aligned truth. These back-buffer readbacks perturb timing. Stationary crop movement requires at least six pixels changing by ≥8 in any RGB channel. This proves change within a source, not accurate trajectory. The deterministic controls above test accuracy.

- Cow behind a fence: 24/24 same-source intervals changed versus 0/9 off. Campfire smoke: 16/24 versus 0/9. Rain against a wall: 15/16 versus 0/8. Snow: 16/16 versus 0/8. Snow used the actual shader with a fixture-only weather split override, not a verified natural biome transition.
- Sword strike: 8/8 moving, median 30.92 px vs 0/8 off. Handoff 164 px vs 540 px off. Other swing windows, including a pan, moved 8/8 with medians around 39–43 px. A hard swing can still leave a faint second edge or jump when the silhouette turns.
- Linked portal interior: 8/8 moving, median .80 px, .67 px handoff. Strafing: 8/8 at .22 px. Off: 0/8, 5 px handoff. A crossing from (3.5, 123, −17.7) reached (25.5, 123, −12.8). Check the rim and recursive views visually on other GPUs.
- Minimap: 8/9 positive fits, one handoff unmeasurable, no measured reversals. Book crops changed in 5/5 and 1/4 same-source steps in two windows; a discontinuity can hold. The text crop was identical for 8/8 same-source intervals. That window did not capture an actual word change. Check arrow alignment, tooltip replacement, chat, clicks and text freshness by hand.

## Reconstruction cost

Hidden Apple GL 4.1 Metal context, 1280×720, spacing 6, no reference images or readbacks during timing. Asynchronous GPU estimates in ms, median / p95. Each rate had 31 pair samples. Draw counts vary with query availability. These are not additive CPU delays or measurements of panel cadence.

| Mixed scene | Full pair | Full draw (n) | Lite pair | Lite draw (n) |
| --- | ---: | ---: | ---: | ---: |
| 120 | 1.464 / 1.593 | .837 / 1.167 (38) | .052 / .062 | .879 / 1.102 (38) |
| 240 | 1.440 / 1.585 | .915 / 1.183 (98) | .051 / .124 | .897 / 1.149 (89) |
| 360 | 1.443 / 1.573 | .914 / .977 (162) | .057 / .062 | .884 / 1.092 (157) |

Lite mainly saves pair work. The camera-only control at 360 had a .286 ms median draw. A full pair plus draw can consume much of a 2.78 ms slot before the game renders. At the solver checkpoint, spacings 4 / 6 / 8 gave .1517 / .1835 / .1840 entity loss and .777 / .383 / .405 ms median mixed 360 pair cost. Balanced uses 6, Quality 4. The five RGBA16F field textures use 8 bytes per cell at strides 16, 8 and three at the selected spacing. At 1708×960 this is 1.29 MiB Balanced or 2.59 MiB Quality. At 3840×2160 it is 6.51 or 13.10 MiB. The four real slots separately cost up to 64 bytes per output pixel for two RGBA8 images and RGBA16F data per slot (100 MiB at 1708×960, 506 MiB at 4K), excluding UI crops, shaderpack, driver and window buffers.

## Compatibility and recovery

The isolated full pack reached the world. With Forge early loading enabled the context probe verified 295 splash renders and 590 overlay draws through cleanup. The lifecycle run changed equipped items, crossed a portal, reloaded shaders and resources, entered the Nether, returned, disconnected, rejoined and exited with status 0. The reduced native-scale run exercised logical resize 640×360→680×390, simulated focus/blur, Undo, disable, re-enable, target changes and reset. With target 60, source IDs 3520–4620 gave 102.6 swaps/s over 10.87 s (7.5 G, 95.1 R, no H, 18 skipped IDs, 8.79/17.31/24.77 ms intervals). The target did not cap faster real rendering. Separate absent and JVM-disabled runs rendered still and pan scenes. No Flow context crash or new fatal error was observed. The existing pre-menu texture error and Psychedelicraft/Veil uniform errors also occurred on the baseline.

The hidden window cannot prove physical minimize, fullscreen, monitor changes, VRR, scanout, Windows NVIDIA startup or real hardware input latency. Native shader scale is not a second GPU vendor. No signoff yet on crowded players, moving structures, natural snow transitions, screen fire vs world fire, lava, glints, distant terrain, water, translucent overlap or all GUI transitions. Inspect these in human QA.

## Player card

1. Use separate test copies. Launcher build 2083 (`f7aab16e`) serves 1.0.3. In the new copy remove only its old AuramFlow jar, put the [1.0.5 release jar](https://github.com/AuramMods/AuramFlow/releases/tag/v1.0.5) in `minecraft/mods`, and replace the **folder** `minecraft/shaderpacks/AuramBliss` with [the matching folder at a7f08a61](https://github.com/AuramMods/Auram/tree/a7f08a61e32259287614cc2538bcc61015ba48ca/minecraft/shaderpacks/AuramBliss). Keep the sibling `AuramBliss.txt` and custom config. Use [1.0.4](https://github.com/AuramMods/AuramFlow/releases/tag/v1.0.4) and pack `64e91d4c`'s AuramBliss for the old baseline. Never load two versions or a replay/probe jar. Keep other mods unchanged. Confirm the active version after any launcher sync.
2. Open **Options → Video Settings → AuramFlow → Overview**. Select **Balanced**, **Display Hz**, **A/B: real only** off, **Apply**. Check **Effective**. Existing settings survive, so explicitly choose these for comparison. Don't restore defaults if keeping saved Custom tuning. Toggle **A/B: real only → Apply** for native. If launch fails, add `-Dauramflow.disable=true` to Prism's Java arguments and restart. Save `latest.log` and any `hs_err_pid*.log`.
3. On a physical 360 Hz RTX 5090, compare native, old direct 360, new direct 360, new 120 alone, new 120 plus external 360, and external alone if available. Keep resolution, scene, FOV, real cap, shader options, refresh, VSync and VRR fixed. Aim for 55–75 real, then try 45–90 and a 20→120 trough. Repeat a steady pan, Quake Pro flick after standing still, reversal, strafe past close fences, swing/equip, rain, snow, mobs, map, tooltips and a portal crossing. Try fullscreen, minimize/restore and switching displays separately.
4. For each run select **Diagnostics → Record 10 seconds → Apply**, close settings immediately and reproduce. Send `minecraft/logs/auramflow-*.json`, GPU/driver, OS, monitor, resolution, Hz, VRR/VSync, real cap, shader settings, build IDs, external product/version/settings, perceived delay and a clip. Flow cannot see external frames or the panel. Include independent presentation timing or high-speed footage when possible. For AMD and Intel try native vs Balanced at 120 and highest available Hz. For Apple compare GLA and native GL where available, scaled vs native resolution, and 20→120. Run the same short route on all three.

Does the first flick start immediately? Is the pan even across real arrivals? What doubles or sticks? Does the two-stage route still look better at the same perceived latency? Consider intermediate reconstruction only if the external advantage survives matched timing. Consider more scenery history only if missing coverage dominates. Consider a compute backend only if repeated GPU timings identify the portable solver as the bottleneck. Wait for these reports before tuning further.
