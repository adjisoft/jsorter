# JSorter 🎬📊

**JSorter** is a collection of high-quality, story-driven algorithmic sorting visualizers built in Java. Unlike traditional real-time visualizers, JSorter operates as a headless rendering engine that procedurally generates pristine 60FPS `.mp4` video files with synchronized, algorithmic audio using FFmpeg.

Each sorting algorithm is treated as a cinematic set piece with its own unique aesthetic, sound design, state-machine-driven storytelling, and visual effects (including procedural day-night cycles, glitch art, and custom post-processing).

---

## 📂 Visualizers

The repository currently includes the following sorting algorithm visualizers:

### 🐈 SleepingSort
The algorithm that sorts by taking a nap. Features a beautiful procedural day-night cycle, glowing moon and sun transitions, sleepy cats, and a dark twist.
*   **Visuals:** Nighttime sky gradients, Cat-themed cards, sleeping Zzz particles, procedural sun/moon arcs.
*   **Audio:** Ambient drones, Lullaby synths, and Morning tones.
*   **Twist:** Procedural RGB-split glitching and an alien jumpscare at midnight.

### 🎲 BogoSort
The highly inefficient, purely randomized sorting algorithm. 

### 🫧 BubbleSort
The classic adjacent-element swapping algorithm visualized.

### ✨ MiracleSort
The algorithm that simply waits and hopes the array is sorted by a miracle (or cosmic bit flip). 

### 🐚 ShellSort
An optimized variation of insertion sort that allows the exchange of far-apart elements.

### 🌌 StarScript (Special Application)
A Procedural Constellation Typography Visualizer. Unlike the headless rendering projects, StarScript is an interactive, real-time Swing application that visualizes text as a living constellation.
*   **Visuals:** Volumetric nebulas, dynamic parallax starfields, and glowing comet particle splines.
*   **Audio:** Real-time additive synthesis (`PadSynth`, `BellSynth`, `PianoSynth`) via Java `SourceDataLine`.
*   **Usage:** Run via `java -cp bin main.StarScript` directly.

---

## 🛠️ Architecture

Each visualizer operates on a custom rendering pipeline:
1.  **State Machine:** A centralized `updateGame(int frame)` method manages the precise frame-by-frame timing of intro sequences, sorting logic, and outro cinematics.
2.  **Headless Java2D Rendering:** Every frame is rendered to an off-screen `BufferedImage` buffer. No Swing windows are used.
3.  **Procedural Audio (`Sound` API):** Audio is fully synthesized from scratch using additive synthesis, oscillators, envelopes, and bitcrushers, writing directly to an audio buffer.
4.  **FFmpeg Pipeline:** 
    *   Video frames are streamed directly to FFmpeg as raw BGRA bytes via `ProcessBuilder`.
    *   Audio is written to a temporary `.wav` file.
    *   Finally, the two streams are seamlessly muxed into a final H.264 `output.mp4`.

---

## 🚀 How to Render

To render the visualizers, use the `render_sync.py` utility located in the `render-sync` directory. This script coordinates the compilation, execution, and video exporting process.

### Requirements
*   **Java Development Kit (JDK) 8+**
*   **Python 3.x** (Optional if your Computer low end)
*   **FFmpeg** (Must be installed and added to your system's `PATH`)

### Execution
You can run the render script from the root of the project:

```powershell
# Render all sorting algorithms in the workspace
python render-sync/render_sync.py all

# Or render a specific algorithm by navigating to its folder and executing it manually:
cd SleepingSort
javac SleepingSort.java
java SleepingSort
```

The resulting high-quality video will be saved in the respective `exports/` folder (e.g., `SleepingSort/exports/output.mp4`).

---

## 🎨 Modifying & Extending

Each sorting visualizer is designed to be self-contained in a single master `.java` file for easy iteration.

*   **To tweak the visuals:** Modify the `renderFrame(int f)` method to adjust `Graphics2D` drawing, colors, or post-processing effects (like RGB glitch tearing).
*   **To tweak the audio:** Edit the subclasses of `Sound` at the bottom of the file (e.g., `AmbientDrone`, `WakeTone`). You can adjust frequencies, ADSR envelopes, or add LFOs.
*   **To tweak the timing:** Adjust the frame-based timeline variables (e.g., `sunriseFrames`, `sunsetCycleFrames`) located at the top of the file.

---
*Rendered with pure Java2D & FFmpeg.*
