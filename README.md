# Spelling Game

An Android app for kids to practise spelling with physical letter tiles in a rack,
read by the phone or tablet camera. All image processing runs on the device.

Kids pick their picture, choose one of five games, build the word in the rack and show it to
the camera. A grown-up adds each new school word list as a word set for that kid.

## What's in the app

- **Kids** tap their own picture. Each kid has their own word sets, progress and stickers.
- **Five games**, all working with any word: Listen and spell (plays the parent's own recording),
  Flash and spell (shows the word for a few seconds, up to two more flashes), Unscramble,
  Hangman (a bear's balloons pop instead of a gallows; guess by holding up one tile), and
  Fill in the blank. The rack is checked by itself once it is held still, or with the Check button.
  Wrong tiles are marked red without giving the answer; a hint is offered after three tries.
  "Type instead" gives on-screen tiles when the rack isn't handy.
- **Grown-ups area**: hold the ⚙ for 3 seconds, then answer a sum. Add kids, add a word set by
  typing, pasting or photographing the school sheet (read on the phone with ML Kit's bundled
  model), record each word, see progress and tricky words, count the tile kit, change settings,
  and back up or restore everything as one zip file.
- **Offline only.** The app asks for camera and microphone, and has no internet permission
  (the network permissions ML Kit's libraries ask for are removed from the manifest).
  Everything is kept in the app's private storage: `data.json` plus an `audio/` folder.

## Modules

| Module | What it is |
| --- | --- |
| `core` | Pure Kotlin game rules, word clean-up, saved data and backups. Tested on a normal JVM. |
| `recognizer` | Pure Kotlin tile reader. No Android, OpenCV or ML dependency, so it is tested on a normal JVM. |
| `template-gen` | Desktop tool that renders A–Z in a few sans-serif fonts into `recognizer/src/main/resources/letter_templates.txt`. |
| `app` | The Android app (Jetpack Compose, CameraX). Built only when an Android SDK is present. |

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
./gradlew :recognizer:test :core:test            # JVM tests, no Android SDK needed
./gradlew :recognizer:test -PtilePhoto=photo.jpg -PtileWord=LINCOLN   # try your own photo
./gradlew :template-gen:run                      # regenerate letter templates
./gradlew :app:assembleDebug                     # needs the Android SDK (Android Studio)
```

CI builds the debug APK on every push; download it from the run's artifacts.

## Setting up the stand

Stand the phone or tablet in landscape behind the rack, screen facing the child, so the front
camera sees the letter side of the tiles. Frames are read as the sensor sees them (not mirrored
like the selfie preview), which puts the tiles in spelling order from left to right. In the
grown-ups area, Settings → "Test the camera and tiles" shows exactly what is read, with a score
per tile. If words come out backwards, turn on "Read tiles right to left" there.

## Signed releases

Release APKs are signed in CI with a key that never leaves GitHub's encrypted secrets
(set up once from the private `signing` repository's **Android signing key** workflow).

To release, change the number in [`VERSION`](VERSION) (for example `0.2.0` → `0.2.1`) and
merge that to `main`. The **Release** workflow then tests, builds a signed APK, creates the
`v0.2.1` tag and publishes a GitHub Release with the APK attached. Merges that don't change
`VERSION` don't release anything.
