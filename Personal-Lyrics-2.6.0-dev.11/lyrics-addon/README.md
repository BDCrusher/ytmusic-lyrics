# BDCrusher Lyrics add-on

Keep official Morphe Patches 2.6.0-dev.11, Third-party lyrics and your
other official selections enabled. Add BDCrusher Lyrics 2.6.0-dev.11-bdc.4
to the same session. Use the original 9.49.53 / 94953240 arm64-v8a APK.

Open Lyrics during playback. The appearance button controls letter wave,
reduced motion, line spacing and optional slow scrolling for untimed lyrics.
The settings and the pull-out's collapsed state are saved for this app.
Manual scrolling holds your place until you tap Resume scrolling, seek
from a lyric line, or begin another recording.

The song's active provider is shown in the pull-out. The arrows and source
menu select among the results Morphe already has for the song. Find next
result and Refresh request Morphe's next candidate using its existing lookup.
Translate and Romanize use the same Morphe actions and display their results
in the Better Lyrics panel. Available credits are shown below the lyrics.
An attached HTTP or HTTPS credit link opens only after you tap it.

Exact lyric taps and the 100 ms timing buttons use Morphe's player and
offset. A track change drops stale renderer output and actions. Morphe
remains visible until a result is ready. The Morphe view button stays
accessible when the controls are collapsed and switches to its native
panel for the current panel session.

The renderer comes from the earlier personal Better Lyrics bundle, with
Braccato 1.21.5 and parsers 0.4.3. See the bundled renderer NOTICE for
sources, attribution and terms.

The add-on contains one selectable patch, an isolated renderer and no
duplicate Morphe settings, branding or extension. The renderer WebView
loads bundled assets. Provider order, credentials and lyrics lookup use
Morphe's existing infrastructure.

Build with the parent checkout's Gradle wrapper, Android SDK Platform
36 and Build Tools 36.0.0. Run -p lyrics-addon :patches:buildAndroid.
The APK regression uses :patches:test and -PoriginalApk and
-PofficialBundle with the two verified files.
