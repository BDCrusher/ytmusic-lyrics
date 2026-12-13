# BDCrusher Lyrics for YouTube Music 9.49.53

The local build uses Morphe Patches 2.6.0-dev.11 at
f21edfd534b0b64876093659fef79b846b65acda and Patcher 2.9.0.
The exact experimental target is Google YouTube Music
9.49.53 / 94953240, arm64-v8a, Android 9 or later. The original supplied
APK has SHA-256 e5730a654b85f2653cc2c2028beca0111f31ba173a617844505ad4ccd0fb2c4a.
Both Google signer SHA-256 digests match upstream compatibility metadata.

## What the new Morphe base brings

- Native TTML import gives user-provided timed lyrics a path into the
  same panel as online sources. The patch already includes Spicy Lyrics
  and displays maker and uploader credit when the provider supplies it.
- The lyrics button can open the panel after it scrolls out of view.
  Translation-only and romanization-only selections survive a song that
  has nothing to convert. The panel stops its ticking in the background.
- Separate panel and fullscreen appearance, a word-highlight preview,
  and duet vocal colors make mixed vocals easier to follow. The
  upstream Canvas background and other artwork-motion choices are
  excluded from this build's lyrics settings.

The TTML import, off-screen entry and conversion changes are covered in
the [Morphe release notes](https://github.com/MorpheApp/morphe-patches/releases/tag/v2.6.0-dev.11).
The appearance changes are in [Morphe 2.6.0-dev.5](https://github.com/MorpheApp/morphe-patches/releases/tag/v2.6.0-dev.5)
and the ticker fix is in [2.6.0-dev.10](https://github.com/MorpheApp/morphe-patches/releases/tag/v2.6.0-dev.10).

## Better Lyrics comparison

Better Lyrics Web 3.1.0.1-canary, commit
adbca8aab67984c41090603b86eb338a49076bb3, improves browser renderer
scroll warm-up, fractional-DPI motion, theme support and line-tap
seeking. Morphe already has a native spring scroll engine, mask
prewarming and Android playback hooks. No phone benchmarks were run.

The Android patch adapts exact line seeking through its own player
bridge. A tap in the last 500 ms now seeks to the line. If the player
rejects the request, the panel keeps its current position and browsing
state. Other seek callers preserve their existing end-of-track policy.
The browser Rust/WebGL renderer and browser theme engine were not ported.
[Better Lyrics canary notes](https://github.com/better-lyrics/better-lyrics/releases/tag/v3.1.0.1-canary)

## Local setup

In a fresh Morphe Manager session, choose this local MPP as the only
patch source, enable experimental app versions and select BDCrusher
Lyrics. The input is the original Google-signed APK. Settings live
under Morphe → Lyrics. The bundle exposes no other selectable patches.
Core Morphe hooks needed for the lyrics panel are private dependencies.

Build with JDK 25, Android SDK Platform 37.0 and the supplied Gradle
wrapper. Run
:patches:buildAndroid to create the MPP. The exact-APK regression
uses :patches:test with --tests *LyricsApkTest and
-PlyricsApk set to the original APK. See LICENSE and NOTICE for
upstream attribution.

