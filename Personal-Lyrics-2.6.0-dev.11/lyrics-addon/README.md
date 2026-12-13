# BDCrusher Lyrics add-on

Use with official Morphe Patches 2.6.0-dev.11 and the original, Google-signed
YouTube Music 9.49.53 / 94953240 arm64 APK. Keep official Third-party lyrics,
BDCrusher Lyrics and your other official selections enabled. Replace the
older standalone BDCrusher source or update it to 2.6.0-dev.11-bdc.2.

The add-on runs after the official patches have installed their hooks. It
uses the official lyrics panel and providers. It redirects line taps to an
exact seek and keeps browsing state when the player declines the seek.
Automatic seeks keep Morphe's normal end-of-track behavior.

No Morphe extension, settings installer, branding dependency or other
selectable patch is included in the add-on. Official settings are under
Morphe → Lyrics. This beta targets the exact official bundle tested, and
fails if the expected lyrics hooks are absent.

From the parent Morphe checkout, run the Gradle wrapper with
-p lyrics-addon :patches:buildAndroid. Run :patches:test with -PoriginalApk
and -PofficialBundle set to the original APK and official MPP for the
combined-source test. Use Patcher 2.9.0 and Android SDK Build Tools 36.0.0.
