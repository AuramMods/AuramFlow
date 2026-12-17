# Hand and portal motion in 1.0.4

The 1.0.3 presenter filled the gaps, but the first-person weapon and linked portal view could stay on one real pose. These checks track the pixels in each layer, not just the FPS counter.

## Fixture

Isolated ShaderLab run, December 17, 2026. Auram 2083 settings, AuramBliss with the portal export from `e77df875`, TAA upscaling at 0.60, motion blur, Hold My Items, OpticsPortals 0.1.20, Embeddium 0.3.31 and Oculus 1.8.0. Apple M4 Max, GLA 1.0.1 (Metal 91.7), Java 17, Forge 47.4.10, 1708 × 960 back buffer, VSync on, 120 Hz target. The hidden test window does not measure physical scanout. FlowReplay limited real renders to 20/s for the layer comparisons. FOV was 85 except for the final fast and variable turns at 110.

Run `tools/hand-portal.txt` in the disposable instance as described in the README. Use `swing spanstrike 116` for the attack, `sweep 20 0.6 -14` for the pan, and `sweep 20 0 0 0.08` for the strafe. The delay in milliseconds picks a short part of the animation, not a specific game tick. Use `tools/surfaces.py` to match back-buffer copies to the swap trace. Restore the same preset between comparisons.

## Landmark positions

Horizontal centers in back-buffer pixels. The first and last positions are real frames. The middle values come from consecutive generated swaps. These are individual examples, not average speeds.

| Scene | Real IDs | First | Intermediate positions | Last |
| --- | --- | ---: | --- | ---: |
| 1.0.3, sword, Performance | 2645–2646 | 1449.83 | 1024.01 × 5 | 1024.01 |
| 1.0.4, sword, Performance | 2596–2597 | 1446.08 | 1367.48, 1293.21, 1219.30, 1104.28 | 928.74 |
| 1.0.4, sword, Quality | 1987–1988 | 1446.83 | 1362.73, 1285.98, 1184.17, 1080.89, 978.72 | 877.50 |
| 1.0.4, sword, Hand motion off | 2823–2824 | 1237.27 | 1323.64, 1323.63, 1323.63, 1323.61, 1323.61 | 1323.60 |
| Portal pillar, pan | 2084–2085 | 770.01 | 769.26, 768.41, 767.54, 766.80, 765.92 | 765.03 |
| Portal pillar, strafe | 2169–2170 | 801.93 | 801.65, 801.24, 800.90, 800.70, 800.52 | 799.93 |
| Portal pillar, Portal motion off | 2855–2856 | 787.00 | 787.00 × 5 | 781.99 |

## Cadence

Run `tools/timeline.py` on `flow.csv` with the listed source ID ranges. Times are CPU swap returns. Submit-to-real measures the wait after a snapshot is ready, not input latency. The artificial limit prevents conclusions about uncapped render throughput.

| Scene | IDs | Seconds | G / R / H per second | Swaps/s | Interval p50/95/99 ms | Submit-to-real p50 ms |
| --- | --- | ---: | --- | ---: | --- | ---: |
| Fixed camera, animated scene, Quality | 1524–1925 | 20.79 | 96.6 / 19.3 / 3.1 | 119.0 | 8.39 / 9.27 / 13.14 | 54.88 |
| Portal strafe, Quality | 2112–2166 | 3.15 | 100.3 / 17.5 / 0 | 117.8 | 8.33 / 10.74 / 17.96 | 14.40 |
| A/B real only | 2947–3009 | 3.10 | 0 / 20.0 / 0 | 20.0 | 50.11 / 58.94 / 59.86 | 0.73 |
| Frozen input images | 3236–3281 | 2.29 | 0 / 19.6 / 99.0 | 118.6 | 8.37 / 9.78 / 15.47 | 6.50 |
| 50° per real render | 3398–3443 | 2.28 | 99.8 / 20.1 / 0 | 119.9 | 8.34 / 9.24 / 11.86 | 10.52 |
| Variable 45–90 request | 3474–3754 | 5.47 | 68.6 / 51.4 / 0 | 120.0 | 8.26 / 9.83 / 10.79 | 11.68 |

No missing real IDs or repeated generated phases in those windows. After frozen input, a 12° mouse turn produced a changed frame 13.2 ms after injection, before the test released the renderer at 85.7 ms. A separate native Apple OpenGL 4.1 shader test covered independently moving hands, edge cleanup, HUD occlusion, invalid portal paths and mismatched owners.

## Limits to retest

The center can move smoothly even when the blade changes shape abruptly. In a simultaneous swing and pan, prediction continued left before the next real pose moved right. The closest real silhouette switches near the midpoint, and overlap or clipping can leave a narrow fragment at the edge. Check these cases with chat visible. A portal rim or invalid link can stay on real pixels. Retest on NVIDIA, AMD and Intel with the same two switches, especially after a portal crossing or item change. Record both passes with **Diagnostics → Record 10 seconds → Apply** and include a clip if possible.
