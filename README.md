# Spelling Game

An Android app for kids to practise spelling with physical letter tiles in a rack,
read by the phone or tablet camera. All image processing runs on the device.

This branch is a **proof of concept for tile recognition** only.

## Modules

| Module | What it is |
| --- | --- |
| `recognizer` | Pure Kotlin tile reader. No Android, OpenCV or ML dependency, so it is tested on a normal JVM. |
| `template-gen` | Desktop tool that renders A–Z in a few sans-serif fonts into `recognizer/src/main/resources/letter_templates.txt`. |
| `app` | Minimal Android camera app: live preview plus the word read from the rack. Built only when an Android SDK is present. |

## How the tile reader works

1. Shrink the frame (longest side ≤ 1000 px) and mark lime-green pixels.
2. Group them into blobs; similar-sized, roughly square blobs are tiles. Tiles are read left to right.
3. Inside each tile the dark pixels are the letter. The tile's tilt and perspective slant are
   measured from its outline and undone.
4. The letter is scaled to a 24×24 grid and compared (correlation) with each template, as-is
   and mirrored. Whichever way fits the whole rack better decides whether the picture is mirrored,
   so photos with back-to-front letters (like a selfie camera) still read correctly.

It takes about 10 ms for a rack crop and under 100 ms for a full 3000×1500 photo on a desktop JVM.

Each tile comes back with a score (≥ 0.8 is a clear read) and the runner-up letter, which
shows where it might confuse letters such as N/M or O/C.

## Build and test

```sh
./gradlew :recognizer:test                       # JVM tests, no Android SDK needed
./gradlew :recognizer:test -PtilePhoto=photo.jpg -PtileWord=LINCOLN   # try your own photo
./gradlew :template-gen:run                      # regenerate letter templates
./gradlew :app:assembleDebug                     # needs the Android SDK (Android Studio)
```

CI builds the debug APK on every push; download it from the run's artifacts.

## Using the PoC app

Stand the phone behind the rack, facing the child, so the camera sees the rack in landscape.
Frames are read as the sensor sees them (not mirrored like the selfie preview), which puts the
tiles in spelling order from left to right with back-to-front letters, as in the test photo. The word appears under the preview,
followed by "…" until it has read the same thing three frames in a row.
"Switch camera" swaps front and back cameras. "Read: right to left" reverses the order, in case a
camera reads the word backwards.

## Signed releases

Release APKs are signed in CI with a key that never leaves GitHub's encrypted secrets
(set up once from the private `signing` repository's **Android signing key** workflow).

To release, change the number in [`VERSION`](VERSION) (for example `0.1.2` → `0.1.3`) and
merge that to `main`. The **Release** workflow then tests, builds a signed APK, creates the
`v0.1.3` tag and publishes a GitHub Release with the APK attached. Merges that don't change
`VERSION` don't release anything.
