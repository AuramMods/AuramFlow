# Shared presentation QA, December 19, 2026

**Ready for human A/B testing, not a launcher release.** Frame generation now controls insertion only. The same AuramBliss finish runs with the box unchecked, on a real endpoint, on a held world and on an intermediate view. No extra future render or predicted aim. The scaled path saved matching time, but the extra capture and display work is not free. These runs do not establish a universal speedup or a locked 240/360 Hz.

## What ran

- Production `AuramFlow-1.0.10.jar` SHA-256 `e5531acd68410ca6647fbf1b6215bed248dbec45ab95ecc475ab87bc26de74ae`. The version was intentionally not bumped. The installed 1.0.10 is **not** this build. Its `819fb06` baseline jar hashes to `644a7221e85dbb83614cd896e74d0456b5e6309e0e18427649e1ef774881dbff`.
- Pack `d462df57`, `minecraft/shaderpacks/AuramBliss/shaders` tree `b6d62e1ea8f3813c609fc211e88cf6d0971c1672`, negotiated `clean1-fece44c1`. The zipped test pack matched all 1,000 shader files byte for byte. Baseline `eb55930f`, tree `d924b8deaa67048bce53d3ef2d856b7aa102bfef`. Options matched excluding comments: TAAU 0.60, sharpening 0.5, motion blur on at 0.5. Do not substitute the live 0.85 profile.
- Apple M4 Max, 128 GB, GLA 1.0.1 Metal, Java 17, Minecraft 1.20.1, Forge 47.4.10, Oculus 1.8.0, Embeddium 0.3.31. Muted, hidden, disposable ShaderLab clients. Reduced runs used four chunks, no DH, 6 GB heap. Full lifecycle used 20 GB, OpticsPortals 0.1.20 and neo-voxy 0.4.84-beta.1. Native Apple GL also ran the offscreen reference tests.
- `./gradlew --offline test build reobfQaJar`: 79 tests, no failures or skips. Checked CRC, mixin manifest, refmap, finish class, packaged GLSL and the actual jar in the client. FlowReplay, the startup agent and the stripe probe are separate QA inputs. Final jar runs: same-JVM comparison, marker, high-refresh stress and terrain. Earlier passes below used the indicated intermediate builds, not a second installation in the pack.

## Does the shader see the right image?

The disposable marker replaces world color with one-pixel screen columns, encodes the selected interpolation phase and fails on an already marked input. All four sets of ten captures passed, including opaque, half-transparent and overlapping HUD controls. A cold disabled launch and a live disable showed only the endpoint color; moving and re-enabled spans each showed both colors. F2 matched the saved pre-swap pixels exactly during motion and after disable. All 857 trace entries had `clean1-35295a36` (49 real, 661 synthesized, 147 repeat **draw types**, not HUD counts). All 46 disabled entries were real with no matching or presenter timing. Deliberately breaking only this program on the preceding build left 856 swaps with no finish, no generated draws and nonblank native pictures. The first recorded swap now retains the revision even when recording begins during a swap.

On the unmodified pack, all 3,206 integrated trace entries in the alternating run had the production revision. All 982 disabled entries were real with no presenter timing or motion. All 3,202 legacy entries had no finish. In separate recovery runs the old mod with the new shader and new mod with the old shader still generated, while `-Dauramflow.disable=true` used native presentation. All three recovery F2s matched. Also started without Flow. Disabling in the menu does **not** exercise recovery.

The [contract and effect experiments](Presentation.md) describe the grade, shutter, camera, HDR and scale controls. With the complete grade at 60%, the moving shutter changed mixed/direct samples by 0.273/0.586 RGB steps versus a same-image zero shutter. Static change was zero, native static mean error 0.022/255. Immersion, emerging, damage and low-health controls changed the output by 1.33/7.61/22.17/22.23 steps; mixed low health changed by 21.91. Native p99 was one step. At 100/85/75/60/50% on an odd viewport, the real-only control stayed within 0.008 mean steps. TAA off and alternate grade/grid settings also ran. The offscreen test kept both real color and surface bytes identical after 0, 1, 3, 5 or 17 insertions, and rejected wrong-owner detail at every scale. This checks the actual pair inputs, not an independent readback of every Iris history texture.

## Motion and lifecycle checks

- **Near terrain.** Final jar, 960×540, 15–20 FPS, target 120. Of same-source intervals in the 750×270 crop, 11/15 moved at the tree, 11/16 at the stepped peak, 15/16 over water and 8/8 in the wet pan. On the separate 15 FPS ridge flyby, 26/31 same-source crops and 5/5 source changes moved. In all four ten-image strips, track the midpoint of the longest contiguous band of dark columns (mean RGB over rows 157–215 below 66). The near ridge advanced 30/36 times, held six and never reversed. Median moving step was about 9 px, worst handoff 34 px. The distant ridge stayed visible through openings. This controlled course is not a natural Voxy mountain flight. A moving crop alone does not prove accurate edges.
- **Weather.** Comparing clean world RGB to a graded composite used to classify even unobstructed pixels as HUD. Use captured opacity instead. The offscreen query detected rain under zero and half coverage, rejected it under opaque UI. Vanilla stationary rain alone didn't exercise the pack weather export. With AuramAtmos at 854×480, rain and particles moved in 7/7 and 5/8 same-source intervals, 0/9 with objects off and 5/8 after restoration. Material debug showed 8,441 rain pixels. Not a rain-only motion score.
- **Other owners.** On the integration builds, the linked portal moved in 23/23 same-source and 4/4 handoff intervals without a reversal. Sword movement varied from 4/8 to 8/8, with a reversal in the latter and poor tracking edge-on. Cow 2/7 and 4/9, smoke 8/8. FBP break bursts moved in 9/9, 8/9 and 8/8, but sparse digging only 0/8, 3/8 and 2/6. The objects-off crop still had a tiny change (at most 15 pixels vs over 16,000 on). Fast player-shadow ranges at 15 FPS were 3.43 and 4.32 px. The two disabled controls differed substantially (25.17 and 2.05 px); no claim of uniform improvement.
- **Camera and UI.** Injected +80°/−80° mouse inputs had no early turn, reversal, overshoot or final error. Readbacks stalled those first movements to 239/168 ms, not a latency benchmark. Nine F2s matched for slow, 1000°/s, variable, off and restored views. In the full pack the two returning map strips advanced 6/9 and 3/9 times without reversal, with feathering visible. Tooltip and book captures included holds, not proof of smooth page turns.
- **Window and lifecycle.** Apply, Undo, off/on, pause, resize to 1179×693, 1024×576 and 1280×720 retained the correct output sizes and saved on/50 ms. Unfocused 13.1 and 12.9 swaps/s at a 15 limit, hidden zero, hover 21.5 (all zero G), refocused 193.6 including holds. The background pillar moved monotonically across all nine intervals.
- **Full client.** Jar `9cbb0cbc` at `bc9d430`, before stationary detection, trace and catch-up fixes. The Forge startup agent verified 1,010 renders, 2,020 overlay draws and correct context through close. GLA retried sharing with a 3.2 core context. Voxy bound its Iris pipeline. All eight snapshots reported `gl=0` across shader and resource reloads, GUI scale, Nether, return, disconnect and rejoin. The game exited normally. The controller timed out during a roughly 175 s reload; resumed the HUD checks separately, and the client closed before the last extra tooltip request. The debug log was not silent: 38 invalid uniform lookups traced to Psychedelicraft/Veil and one `glTexImage2D` max-size probe also seen without Flow. No Flow stack in those errors. Fullscreen needs the runner's separate QA display, unavailable here.

## Timing

1280×720, 85° FOV, 60 FPS Minecraft cap, 50 ms added interpolation limit. `tools/evaluate.py` discards the first 0.5 s of each pan. R counts the first use of a new source once, G counts additional moving outputs, H counts holds. Production includes skipped IDs. Useful coverage divides R+G by the larger of elapsed target slots and observed intervals plus inferred gaps. Gaps are missing slots based on rounded intervals, not driver events. Ages and intervals are in ms. These are **CPU swap returns**, not measured scanout or input-to-photon latency. The host reported 240 Hz. No physical 360 Hz test.

**Same JVM, same zip name and options, final jar.** Switch integrated → old → old → integrated with a real shader reload at each change. Alternate generation order within each pair. VSync on, target 120, 45°/s, about 8 s each. Each snapshot confirmed a lit Oculus pipeline. No recorded presentation failures.

| Shader | Produced/s | R / G / H per s | Useful | Gaps | Interval p50/95/99 | First use p50/95 | Output pose age p50/95 |
| --- | ---: | --- | ---: | ---: | --- | --- | --- |
| Integrated 1 | 52.9 | 51.9 / 60.0 / 2.2 | 91.3% | 71 | 8.44/12.48/26.22 | 8.91/16.49 | 27.67/43.85 |
| Legacy 1 | 53.3 | 53.3 / 66.0 / 0.2 | 99.0% | 8 | 8.36/10.16/11.19 | 8.04/12.64 | 25.34/29.03 |
| Legacy 2 | 52.5 | 51.6 / 60.5 / 1.5 | 91.2% | 77 | 8.39/12.43/23.12 | 8.70/17.22 | 26.46/34.93 |
| Integrated 2 | 47.2 | 44.1 / 57.1 / 8.0 | 82.1% | 117 | 8.49/14.84/31.52 | 9.67/23.53 | 30.02/71.87 |

Real-only produced 55.3/52.9/41.8/53.2 per second in that order with **zero G, H or skipped IDs**. Median submission to swap was 2.06/1.90/2.01/1.61. Production varied even without matching. In the last integrated pan render-to-submit p95 was 30.59 vs 13.05 in the first; the unmodified legacy real-only second pan had a 136.54 ms p99 interval. The final integrated runs lost useful slots relative to the legacy controls. Do not attribute that entire difference to either the GPU shader or host contention.

An earlier integrated pan exposed a separate clock bug: one missed render could leave a double-length interval playing until the next ready source was replaced, repeatedly skipping every other render. `longestStride2` counts consecutive +2 source transitions after collapsing multiple displays of one ID. The worst integrated span went from 100 consecutive skips to 3 after bounded catch-up when a shorter interval is ready. Its median pose age went from 51.08 to 30.02 ms. The deterministic 21 ms regression failed before the fix and passed afterward at 120, 240 and 360 Hz. A late frame can still be skipped. There is no additional queue.

**Cost, not just FPS.** Median GPU pair / draw including finish / real blit were 0.19/0.45/0.26 and 0.31/0.47/0.26 in the integrated pans. Legacy pair / draw were 0.68/0.37 and 0.38/0.37. The light tier ran on 56/39% vs 6/38%, so pair time is not an isolated scale comparison. Median CPU copy / draw / swap were 0.23/0.63/0.90 and 0.24/0.65/0.99 integrated vs 0.12/0.35/0.51 and 0.16/0.48/0.92 legacy. GPU copy timing was unavailable with overlapping queries. Timers overlap and must not be summed. Java RSS sampled every two seconds peaked at 3,242,672 KiB across the alternating run. See [resource costs](Presentation.md#resource-costs) for texture estimates, not measured VRAM.

**Both old components vs both new, before the clock fix.** Separate clients, matched `post.replay`, integrated jar prefix `78daf409`, VSync on. At 20 → 120, old vs integrated: production 19.9 → 19.3; R/G/H 19.9/89.8/3.6 → 19.3/84.7/8.0; useful 88.6 → 83.7%; gaps 87 → 102; interval 8.46/13.40/23.89 → 8.49/13.45/22.74. Median GPU matching fell 0.37 → 0.21, draw rose 0.37 → 0.50, CPU copy rose 0.24 → 0.36. Median render-to-first 16.91 → 19.10, pose age 58.79 → 59.97, sample lag behind the source 21.39 → 18.68. The 50 ms setting bounds interpolation after submission, not all rendering and swap time. Variable and capped production fell 47.4 → 33.1 and 42.4 → 30.8. With generation off the 20/variable/capped runs produced 19.7/42.5/23.7 vs 15.8/20.3/26.2, all real. Peak sampled RSS in KiB, on 2,158,560 → 1,536,432 and off 2,065,056 → 2,019,392. This variability prompted the alternating check above.

**High refresh, old jar + shader vs final jar + shader.** VSync off, software targets, same options and scene in separate clients. The variable 45–90 request still obeys the 60 cap. Windows are 7.2–9.4 s. Each cell lists old → final. The whole refresh period is 4.17 ms at 240 and 2.78 ms at 360, not time reserved for post.

| Request / target | Produced/s | R / G / H per s | Useful | Gaps | Interval p50/95/99 | Submit to first use p50/95 |
| --- | ---: | --- | --- | --- | --- | --- |
| 15 / 120 | 15.0 → 15.0 | 15.0/71.1/25.3 → 15.0/74.1/27.2 | 69.9 → 73.2% | 97 → 45 | 8.39/14.16/23.02 → 8.33/11.87/17.30 | 9.04/16.93 → 9.33/15.83 |
| Cap / 240 | 48.8 → 47.4 | 39.7/184.4/1.9 → 47.3/169.0/2.0 | 92.7 → 89.0% | 147 → 230 | 4.17/6.13/10.52 → 4.19/7.74/13.08 | 9.33/17.94 → 7.13/16.78 |
| Variable / 240 | 47.8 → 47.7 | 47.8/171.6/1.8 → 47.6/161.1/4.5 | 89.0 → 85.0% | 183 → 234 | 4.19/7.61/9.96 → 4.23/8.01/12.21 | 9.14/16.30 → 7.22/14.95 |
| Cap / 360 | 49.3 → 43.2 | 48.6/215.0/5.1 → 40.0/204.2/30.6 | 72.9 → 67.3% | 851 → 816 | 3.11/7.91/12.01 → 2.93/7.25/17.22 | 8.54/19.69 → 6.33/23.73 |
| Variable / 360 | 47.9 → 44.2 | 47.7/259.9/2.7 → 42.8/207.4/19.1 | 83.8 → 68.7% | 419 → 696 | 2.92/6.04/8.44 → 3.01/7.40/16.31 | 7.16/13.96 → 7.26/21.27 |

At capped 240, skipped IDs fell from 85 to 1 and median pose age from 34.36 to 30.87 ms, despite lower total coverage. At capped 360, pose age p50/p95 changed from 34.31/45.87 to 31.32/67.11 ms. Across both 360 pans, gaps over 50 ms **between submissions of consumed sources** increased from 1 to 26. Swaps over 16 ms rose from 12 to 54. In the capped pan render-to-submit p99 rose from 25.14 to 58.54 ms, while median pair/draw GPU cost changed from 0.12/0.32 to 0.11/0.42 ms. The extra draw cost matters, but those larger stalls also affect the renderer. Light tier use was 99.5% vs 77.9%. At 240 the recorded missed-deadline deltas were 232 → 309 and at 360 they were 1,328 → 1,039; these cover the shorter diagnostic windows, not the slot estimates in the table. Peak sampled RSS was 2,916,560 → 2,864,976 KiB. Repeat under controlled load before treating any difference as a portable performance number.

Above a 30 Hz target the final client produced 47.2/s, presented 46.4 R, zero G and 1.0 H/s with zero median sample lag. All 6,779 recorded high-refresh fixture swaps, including the 30 Hz window, carried the pack finish. An earlier 854×480 cap=target=30 run reached only 23.5 real/s, so correctly filled some intervals. Above/equal/below cap F2s matched exactly. Exact equal-rate behavior is covered by `CadenceTest.tracksSlotsWithFreshRealPriority`, not inferred from that cap.

## Reproduction

Start with [Isolated game replay](Reference.md#isolated-game-replay). Use fresh directories and only a disposable save. Keep the runner hidden and muted. Substitute the **pack** options and `--config "$PACK/minecraft/config/auramflow.json"`. For the cold-off variant supply a temporary `auramflow.json` containing `{"enabled":false,"maxLatencyMs":50}`. For reduced runs remove `--full`, use `--near-distance 4 --heap 6g --max-fps 60 --size 1280x720 --timeout 680` and add `--mod "$AURAM_MODS/gla-1.0.1.jar" --mod "$AURAM_MODS/auramphoton-compat-0.1.0-dh333.jar"`. Use the matching FlowReplay jar for each mod revision; the old mod has no Finish class. Never put either probe in the live pack.

| Runner `--lifecycle` | Controller `tools/replay.py "$out/game"` input | Check |
| --- | --- | --- |
| `tools/landmark.txt` | `tools/post.replay` | `python3 tools/evaluate.py "$out/game"`; only the initial 20, variable and capped windows after Apply, not screenshots |
| Same with `wait 57` extended to `wait 100` | `tools/high.replay` or `tools/headroom.replay` | Same scorer. For headroom use 854×480 and `tools/screenshots.py "$out/game/minecraft" above equal below` |
| `tools/landmark.txt` | `tools/presentation.replay` | Follow the [marker instructions](Presentation.md), then `python3 tools/screenshots.py "$out/game/minecraft" motion off` |
| `tools/landmark.txt` | `tools/resize.replay` | Compare dimensions and draw kinds in `spanodd`, `spanoff`, `spanback` |
| `tools/terrain.txt` | `tools/terrain.replay` | 960×540. `python3 tools/scene.py "$out/game/minecraft" spanridge --crop 100 60 850 330`; repeat each label, excluding stationary weather without AuramAtmos |
| `tools/crossing.txt` | `tools/atmos.replay` | 854×480 plus AuramAtmos. Score `spanrain`, `spanrain2`, `spanrainoff --held`, `spanrestored` at `--crop 70 65 670 285` |
| `tools/lifecycle.txt` | `tools/lifecycle.replay` | Full client, 854×480. Follow [Forge startup](../README.md#check-forge-startup). Check the console through rejoin and exit, not just the replay's last action |

Prepare an alternating test from the unmodified baseline and candidate without changing checkouts:

```sh
mkdir -p "$out/legacy"
git -C "$PACK" archive eb55930f minecraft/shaderpacks/AuramBliss | tar -x -C "$out/legacy"
python3 tools/paired.py "$out/pair" "$PACK/minecraft/shaderpacks/AuramBliss" \
  "$out/legacy/minecraft/shaderpacks/AuramBliss"
```

Use `--shader "$out/pair/AuramBliss.zip" --lifecycle "$out/pair/paired.txt"`, controller script `"$out/pair/paired.replay"`, then `python3 tools/evaluate.py "$out/game"`. The runner must replace the contents under the same pack name to preserve options. Check `finish` in every export and `QA_STATE` at each reload. Exclude image capture, startup and shader compilation from timing.

## Human test card

1. Use a disposable copy with the candidate jar and shader **together**. Keep the same world, cap and shader options. Start with generation unchecked, then Apply on → off → on. Check grading, edges, droplets, damage and sharp text. Off should show zero generated FPS without a reload.
2. Try native and 60% with blur off, then on. Pan slowly, flick and reverse with a mouse and controller. Fly past leaves and peaks at 15–20 real FPS; check water, portals, swinging, digging, shadows, rain and the minimap rim. Test fullscreen, focus, shader reload, reconnect and shutdown.
3. On physical 240/360 Hz panels, cap Minecraft at 60, then vary the load. Compare VSync and VRR. Report actual refresh, GPU/driver, resolution, scale, cap and latency setting. Verify physical delivery independently of the minimap. Windows NVIDIA/AMD/Intel, native GL game runs and real controllers still need testing.
4. Take F2 in both modes. Run `/auramflow record` before each ten-second reproduction. Send both `minecraft/logs/auramflow-*.json` files, screenshots and a short clip for pacing. For a startup failure add `-Dauramflow.disable=true` in Prism and restart. Remove it and restart to retest.
