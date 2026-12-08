# Clarify — forensic photo & video review (v0.1)

An Android app for reviewing photo and video exhibits without ever touching the original file.
Built for a phone running Android 17 / MagicOS 11.

## What it does today

- **Import** a photo or video from anywhere the system file picker can reach (USB-C card reader,
  Downloads, a connected camera, cloud drive). The file is copied into the app's private storage
  once, and its **SHA-256 hash is computed during that copy**.
- **Review** the picture with **non-destructive adjustments**: brightness, contrast, saturation,
  grayscale and invert. The stored original is never rewritten.
- **Videos**: scrub to any point and pull the frame at that moment out as a still, then treat it
  like a photo.
- **Export** an adjusted still as a new PNG next to the original. The exact parameter values are
  written into the operation log along with the hash of the new file.
- **Verify** the stored original against the hash recorded at import — the tamper check.
- **Report**: generate a PDF containing the exhibit details, EXIF summary, hash, verification
  result and the full processing log, then share it.
- Every action is timestamped in a per-exhibit operation log.

## What it does not do yet

- No proprietary CCTV/DVR container support (that needs FFmpeg, phase 2).
- No deconvolution, denoise, CLAHE, stabilization, frame averaging or measurement.
- No GPU shader pipeline — adjustments are linear pixel operations, not a filter engine.
- No chain-of-custody signing, no external timestamping, no validation harness.
- Single-user, on-device storage; no case management across exhibits.

## Opening and running it

1. Install Android Studio (the current release supports API 37).
2. **File → Open** and choose this folder (`clarify`).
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

## Where the pieces live

| Path | What it is |
| --- | --- |
| `data/EvidenceStore.kt` | Import, hashing, JSON metadata, operation log, export, verification |
| `media/Imaging.kt` | Bitmap decoding, EXIF rotation, adjustment maths |
| `media/VideoFrames.kt` | Frame extraction from video |
| `report/Report.kt` | PDF report writer |
| `ui/DetailScreen.kt` | Preview, sliders, export, verify, report |
| `MainActivity.kt` | Exhibit list and import flow |

## Design notes worth keeping

- The original is written once with `fd.sync()` before anything reads it, then hashed as it is
  copied. Every later file is additive.
- Bitmaps are decoded at a bounded size (2048 px for display, up to 6000 px for export) so a
  200 MP still does not exhaust the memory budget Android 17 enforces.
- Anything long-running belongs in a foreground service before this app handles hour-long video.
