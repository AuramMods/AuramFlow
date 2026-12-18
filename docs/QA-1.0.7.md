# AuramFlow 1.0.7: turns and screenshots

The 1.0.6 camera could pass the end of a mouse turn and then move backwards. The warp compressed pixels near the edge when that guessed view ran out of scenery. F2 read Minecraft's own render, so it missed both problems. Flow now displays angles between two completed views, uses the other view to fill exposed edges where possible, and stops at the last known angle if the next render is late. This costs about one real frame during steady generation (17 ms at 60 FPS, 50 ms at 20 FPS).

## Isolated game checks, December 18, 2026

Apple M4 Max, GLA 1.0.1, Java 17, Minecraft 1.20.1, Forge 47.4.10, Auram `ced4533d`, 1708 × 960, 120 target, VSync on, 110° FOV setting. The two runs used AuramBliss at 0.60 scale with TAA upscaling and 1.00 without it. Both kept shader motion blur on at 0.5. The control was 1.0.6 with only the screenshot change (`b8addab`), at 0.60. All runs used the disposable ShaderLab fixture, not a player save.

- **F2:** All eight active screenshots in each run matched an independently captured generated window frame pixel for pixel in RGB, including the HUD and a capture after re-enabling Flow. With Flow disabled Minecraft saved its normal screenshot. These are window submissions, not a read of the display panel or a rewind to the instant the key went down.
- **Mouse:** During a 12° flick, the control overshot the observed real camera range by 4.65° and corrected five times. Neither new run overshot or reversed on the flick or return. The largest step on the outward flick fell from 6.60° to 2.17° scaled and 2.12° native. The return fell from 12° to 1.75° and 2.93°. No sample moved ahead of the new real view. First movement took 131–146 ms with an intentional 85 ms render stall and synchronous QA image captures. This is not normal input latency.
- **Visual inspection:** The sampled turns no longer showed the control's broad edge stretch. Fast turns still showed blur and some ghosting near a newly visible wall. If neither real image covers a corner, the shader mirrors nearby pixels. Shader motion blur is a separate effect already present in the source images.

| Pan | Seconds | Swaps/s | New renders/s | Extra motion/s | Holds/s | Useful slots | Interval p50/95/99, ms |
|---|---:|---:|---:|---:|---:|---:|---|
| Scaled 30°/s | 4.25 | 112.4 | 18.3 | 85.6 | 8.5 | 85.5% | 8.41/12.12/22.64 |
| Scaled 1000°/s | 2.37 | 119.0 | 19.8 | 99.1 | 0.0 | 99.3% | 8.27/10.96/11.90 |
| Native 30°/s | 4.23 | 119.3 | 19.9 | 97.0 | 2.4 | 97.4% | 8.38/10.27/11.93 |
| Native 1000°/s | 2.27 | 118.3 | 19.9 | 98.0 | 0.4 | 97.8% | 8.35/10.18/12.93 |

These short 20 FPS target runs measure swap returns. Variable 45–90 requests reached only 37.0 and 35.5 produced frames/s here, with 89.9% and 89.0% useful slots respectively. The camera can still pause if the real renderer stalls. No Windows, physical 360 Hz or controller run is implied.

## Reference images

At width 640 the 20 → 120 spin tracked all 98 eligible projected steps without a miss, reversal or repeat. The p95 step error was 1.12%. On 40 withheld images, p95 normalized image error went from 0.0893 in 1.0.6 to 0.0050. Each version is scored at its own intended sample time, **not** at matched input delay. The simulated 360 Hz reversal still had two reversed landmark steps (previously seven). The interrupted run and both 240 and 360 Hz mixed runs each had a repeat. Some mixed-scene portal, entity and weather errors increased. These fixtures cannot establish display cadence.

## Reproduce

Follow [the isolated runner instructions](Reference.md#isolated-game-replay) with `hand-portal.txt`. Run the controller once per fresh instance. Wait for the runner to exit before analysis. In this fixture the effective projection was 121° vertically with 5° pitch. Only score the blue edge when it is visible and unambiguous.

```sh
python3 tools/replay.py "$out/game" tools/camera.replay
python3 tools/screenshots.py "$out/game/minecraft" slow slow2 slow3 fast fast2 fast3 variable restored
python3 tools/aim.py "$out/game"
python3 tools/evaluate.py "$out/game"
python3 tools/turns.py "$out/game/minecraft" spanfast spanfast2 spanfast3 spanfast4 --pitch 5 --fov 121
./gradlew reference --args="$out/reference direct full 640 6"
python3 tools/reference.py "$out/reference"
```
