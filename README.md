# Clarify — forensic photo & video review (v0.3)

An Android app for reviewing photo and video exhibits without ever touching the original file.
The examination workspace follows the **chain-of-filters** model used by professional forensic
suites such as Amped FIVE, adapted to a phone: every process is a filter on a non-destructive
chain, with a library, per-filter settings, a history strip, a viewer with source/output
comparison modes, non-destructive annotation overlays and a report that records the chain and the
marks.

Amped FIVE is a product of Amped Software. Clarify is an independent app and is not affiliated
with Amped Software.

## The workflow

1. **Import** a photo or video from anywhere the system file picker can reach (USB-C card reader,
   Downloads, a connected camera, cloud drive). The file is copied into private storage once, and
   its **SHA-256 hash is computed during the copy**.
2. **Build a chain.** Open the exhibit, pick a filter from *Filters* (Adjust / Correct / Filter),
   and it is appended to Chain 1. Every step can be configured, bypassed, duplicated, re-ordered
   or deleted at any time. Filters are never baked into the source.
3. **Tune it in Filter Settings.** Each filter exposes a small, explicit set of parameters with
   live values. Disabled steps stay in the chain but are skipped.
4. **Compare with the input.** *Show Input* bypasses the whole chain without changing it. The
   *Examine* tab adds locked source/output views: side by side, blink, absolute difference, wipe
   and overlay. The viewer's *Compare* button cycles through the modes; none of them alter the
   chain or the stored pixels.
5. **Annotate.** The *Examine* tab also has non-destructive overlay tools: arrows, boxes, text
   labels and pixel measurements. Annotations are stored with the exhibit in `annotations.json`,
   normalized to the image, and appear in Single view and in the report. Video marks are tied to
   the frame where they were placed. They are overlays, not filters, and never change evidence
   pixels.
6. **Inspect the frame.** Zoom the worked preview from fit to 12×, pan with one finger, and
double-tap to return to fit. The viewer never pretends to be source-pixel-accurate: the tab says
`PREVIEW`, and the *Pixel* control maps one preview pixel to one screen pixel. Videos get a
timeline that steps by the container's reported frame rate, or shows a 40 ms step when the file
does not report one.
7. **Export** a rendered PNG next to the original. The exact enabled chain, in order, the rendered
pixel dimensions and the hash of the new file are written into the operation log. The ribbon's
*Share* action (and *Info → Exported stills*) hands the PNG to another app so it is not trapped in
private storage. Overlay annotations are not baked into this PNG; they are reported separately.
8. **Verify** the stored original against the hash recorded at import — the tamper check.
9. **Report** a PDF containing the exhibit details, software version, EXIF summary, hash,
   verification result, a source/chain-output comparison at the examined video frame with the
   annotations drawn on the output, the annotation list, the full saved filter chain (including
   bypassed steps) and the processing log. The PDF is kept in report storage, listed under
   *Info → Generated reports* so it can be shared again, and its own SHA-256 is appended to the
   processing log.

The chain is saved with the exhibit in `chain.json`; overlay annotations are saved separately in
`annotations.json`. Adding, moving, disabling or tuning a filter updates the chain; export,
verification and report generation append timestamped entries to the operation log. Undo keeps the
last 20 actions and coalesces a parameter drag into one step; the History header names the action
it will undo. On a wide screen the workspace becomes a two-pane layout with the viewer on the left
and the filter/examine panels on the right, like a desktop suite; the chain is then selected from
the History tab.

## Filter library

| Group | Filters |
| --- | --- |
| **Adjust** | Brightness / Contrast, Exposure, White Balance, Saturation, Levels, Smart Adjust |
| **Correct** | Unsharp Mask, Denoise, Rotate / Flip |
| **Filter** | Grayscale, Invert, Edge Detect, Posterize, Pixelate |

The engine is deliberately deterministic:

- tonal and colour filters are fixed per-pixel mappings (LUTs / channel maths);
- Unsharp Mask and Denoise use a separable box kernel, with Unsharp Mask adding the high-frequency
  difference back over a threshold;
- Edge Detect is a fixed Sobel operator on luminance;
- Rotate / Flip only relocates pixels and never resamples;
- Pixelate averages fixed square blocks;
- Smart Adjust is a global 0.5–99.5% luminance stretch with a strength blend, not a generative or
  locally hallucinated enhancement.

Spatial radii and block sizes are quoted at a **1440 px reference long edge** and scale with the
render size, so a 2 px unsharp radius looks the same in the preview and in a larger export. The
engine is covered by JVM unit tests (`./gradlew :app:testDebugUnitTest`).

Nothing is added, removed or generated by the filters. Bypassed filters are recorded in the report
but do not contribute to the render. Annotations are overlays: they are listed and drawn in the
report, but they never modify the evidence pixels.

## What it does not do yet

- No proprietary CCTV/DVR container support (that needs FFmpeg, phase 2).
- No deconvolution, CLAHE, stabilization, frame averaging, super resolution, object tracking or
  photogrammetry.
- No calibrated world-space measurement: measurements are preview pixels. Annotations can be
  deleted but not moved, resized or edited after placement. Marks are tied to the image orientation
  at placement, so reordering a Rotate/Flip step afterwards can misalign them.
- No multi-exhibit comparison: Compare is source against the current chain output.
- No video playback: clips are scrubbed and single frames are examined.
- No GPU shader pipeline; filters run on the CPU at a bounded preview/export size. A long spatial
  chain can take a few hundred milliseconds to re-render on a phone.
- No chain folders, presets, bookmarks or multi-chain projects.
- No redo; the bounded 20-step undo stack moves backwards only.
- Pixelate is not a certified redaction.
- No chain-of-custody signing, external timestamping or validation harness.
- Single-user, on-device storage; no case management across exhibits.

## Opening and running it

1. Install Android Studio (the current release supports API 37).
2. **File → Open** and choose this folder (`clarify-android`).
3. Let Android Studio sync. It will download the Gradle wrapper, the Android SDK platform 37.1
   and the Compose libraries the first time.
4. On the phone: Settings → About phone → tap *Build number* seven times, then enable
   **USB debugging** in Developer options. Plug it in and accept the debugging prompt.
5. Pick the phone in the device dropdown and press **Run**.

Command line alternative, with the phone connected:

```
./gradlew installDebug
adb shell am start -n com.clarify.evidence/.MainActivity
```

Run the engine tests on the JVM:

```
./gradlew :app:testDebugUnitTest
```

## Where the pieces live

| Path | What it is |
| --- | --- |
| `media/Filters.kt` | Filter types, parameters, chain model and the pixel engine |
| `media/Annotations.kt` | Annotation model, normalized coordinates and pixel measurements |
| `media/CompareEngine.kt` | Testable absolute-difference comparison core |
| `data/EvidenceStore.kt` | Import, hashing, chain/annotation persistence, JSON metadata, log, export, verification |
| `media/Imaging.kt` | Bounded bitmap decoding and EXIF rotation |
| `media/VideoFrames.kt` | Frame extraction and preview scaling |
| `media/FiltersTest.kt`, `media/CompareEngineTest.kt` | JVM tests for filters, comparison and measurements |
| `report/Report.kt` | PDF report writer: chain snapshot, annotated comparison page, version and file hash |
| `ui/DetailScreen.kt` | Workspace: header, ribbon, viewer, chain strip, tabs and actions |
| `ui/Examine.kt` | Compare modes and annotation tool controls |
| `ui/Viewer.kt` | Zoom/pan comparison viewer and annotation drawing overlay |
| `ui/Panels.kt` | Filter library, filter settings, history, video timeline, histogram and info |
| `ui/Theme.kt`, `ui/Icons.kt`, `ui/Controls.kt` | Workbench styling, line icons and dense parameter controls |
| `MainActivity.kt` | Project browser, import flow, search, sort and thumbnails |
| `res/mipmap-anydpi-v26/ic_launcher.xml` | Adaptive launcher icon |

## Design notes worth keeping

- The original is written once with `fd.sync()` before anything reads it, then hashed as it is
  copied. Every later file is additive.
- The saved chain and `meta.json` are written atomically (temp file + `ATOMIC_MOVE`). If a chain
  cannot be parsed, it is copied aside as `chain-unreadable-<time>.json` before an empty chain is
  shown, so the unreadable state is not silently thrown away.
- Previews are decoded at up to a 1280 px long edge. Exports use the stored source below a 4096 px
  sampling bound; because sampling halves the source, the rendered size can be below that bound,
  and the actual dimensions are recorded in the operation log. The manifest enables `largeHeap`.
- The filter engine works on reused `IntArray` frames; spatial filters allocate the working frame
  plus one blur buffer (the box blur creates its own row-pass temporary). It is a sliding-window
  O(n) pass, so radius does not change render time dramatically.
- Export and report snapshot the chain and frame time before starting, and flush `chain.json`
  first, so the output and its logged snapshot describe the same chain and frame even if the UI is
  touched during the operation. `chain.json` remains the current working state and may legitimately
  move on after an output is written; the output's log entry is its immutable provenance.
- Exported PNGs and generated PDFs are encoded into a temp file, synced, hashed and atomically
  renamed. Output lists show only files named by a processing-log entry, so an interrupted
  operation cannot leave a partial file (or an unlogged file) offered for sharing.
- Report images are decoded from the source at report time, not borrowed from the live viewer, so
  pressing Report immediately after scrubbing a video records the frame that was selected.
- Annotations use coordinates normalized to the displayed image, so they survive preview scaling and
  a different screen size. Video marks also store the frame time and are shown only on that frame.
  They are saved atomically with `annotations.json`, are not part of the filter chain, and are only
  drawn into the report's comparison image — never into the exported PNG. The report draws the marks
  for the examined frame and lists every mark with its frame time.
- Difference mode is an absolute per-channel difference with a user-selectable gain. Like the other
  compare modes, it is a view-only aid; it does not change per-pixel evidence and is not a measure
  of evidential dissimilarity.
- Anything long-running belongs in a foreground service before this app handles hour-long video.
