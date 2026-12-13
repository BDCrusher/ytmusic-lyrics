# BDCrusher Lyrics add-on

Keep official Morphe Patches 2.6.0-dev.11, Third-party lyrics and your
other official selections enabled. Add BDCrusher Lyrics 2.6.0-dev.11-bdc.3
to the same session. Use the original 9.49.53 / 94953240 arm64-v8a APK.

The add-on restores the personal Better Lyrics renderer for timed words
and syllables, letter-wave animation, scrolling, and the collapsible
copy and timing controls. It feeds the selected Morphe result into the
renderer and uses Morphe's playback clock. Exact lyric taps and the 100 ms
timing buttons use the native player and offset. A track change drops
stale output. Morphe remains visible until a result is ready. The Morphe
view button returns to the original controls during the current panel
session. Sources, translation, and romanization remain in Morphe view.

The restored renderer comes from the earlier personal Better Lyrics
bundle, with Braccato 1.21.5 and parsers 0.4.3, and uses the exact-tap
behavior from the current web canary as a reference. The canary's
Rust/WebGL rewrite has not been integrated into the Android bridge.
See the bundled renderer NOTICE for the sources, attribution and terms.

The add-on contains its own isolated renderer and carries no duplicate
Morphe settings, branding or extension. There are no other selectable
patches. The renderer WebView loads bundled assets only.

Build with the parent checkout's Gradle wrapper, Android SDK Platform
36 and Build Tools 36.0.0. Run -p lyrics-addon :patches:buildAndroid.
The APK regression uses :patches:test and -PoriginalApk and
-PofficialBundle with the two verified files.
