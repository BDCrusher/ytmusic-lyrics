"""Rebuild the isolated Braccato asset with the Android scroll and seek behavior."""
from pathlib import Path, PurePosixPath
import argparse
import base64
import hashlib
import io
import subprocess
import tarfile
import tempfile
import urllib.request

VERSION = "1.22.0"
URL = f"https://registry.npmjs.org/@braccato/core/-/core-{VERSION}.tgz"
INTEGRITY = "az3MnvS+OgHQ9UjkOat1aho09fOQYsYY+uQeZZHzRP2H5kqu6xkgb2v8Bq0BMJ/fLB1wXAxZtslb+diIzLJF7w=="
ADDON = Path(__file__).resolve().parent
ASSETS = ADDON / "patches/src/main/resources/bdcrusher-lyrics"


def replace(path, old, new):
    source = path.read_text(encoding="utf-8")
    if source.count(old) != 1:
        raise ValueError(f"Unexpected source in {path.name}")
    path.write_text(source.replace(old, new), encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--esbuild", required=True, type=Path)
    args = parser.parse_args()
    with urllib.request.urlopen(URL, timeout=30) as response:
        blob = response.read()
    if base64.b64encode(hashlib.sha512(blob).digest()).decode() != INTEGRITY:
        raise ValueError("Braccato package verification failed")
    (ADDON / "build").mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=ADDON / "build") as temporary:
        root = Path(temporary)
        with tarfile.open(fileobj=io.BytesIO(blob), mode="r:gz") as archive:
            for item in archive:
                name = PurePosixPath(item.name)
                if item.isfile() and name.parts[0] == "package" and ".." not in name.parts:
                    path = root.joinpath(*name.parts[1:])
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_bytes(archive.extractfile(item).read())
        dist = root / "dist"
        replace(dist / "view.js", "seek: timeS => engine.host.seek(playerTimeForLyricTime(engine, timeS)),",
                "seek: timeS => engine.host.seek(timeS),")
        replace(dist / "engine/userScroll.js", "noteUserScroll(engine, lyricsAreUnsynced) {",
                "noteUserScroll(engine, lyricsAreUnsynced, manual = false) {")
        replace(dist / "engine/userScroll.js", "    if (lyricsAreUnsynced) {",
                "    if (!manual && lyricsAreUnsynced) {")
        replace(dist / "engine/userScroll.js", "else if (engine.skipScrolls > 0) {",
                "else if (!manual && engine.skipScrolls > 0) {")
        replace(dist / "engine/userScroll.js", """    engine.scrollResumeTime =
        now + (lyricsAreUnsynced ? UNSYNCED_USER_SCROLL_RESUME_DELAY_MS : USER_SCROLL_RESUME_DELAY_MS);""",
                "    engine.scrollResumeTime = Infinity;")
        replace(dist / "renderer.js", "noteUserScroll() {", "noteUserScroll(manual) {")
        replace(dist / "renderer.js", "noteEngineUserScroll(engine, hasUnsyncedLyrics(engine));",
                "noteEngineUserScroll(engine, hasUnsyncedLyrics(engine), manual);")
        entry = root / "android-core.js"
        entry.write_text(
            'export {createLyricsRenderer, resetPlaybackClock, injectTranslation, injectRomanization, '
            'removeTranslation, removeRomanization} from "./dist/index.js";\n', encoding="utf-8")
        license_path = dist / "LICENSE"
        license_text = license_path.read_text(encoding="utf-8")
        header = f"/*! Braccato Core {VERSION} (MIT)\n{license_text.rstrip()}\n*/"
        subprocess.run([str(args.esbuild.resolve()), entry.name, "--bundle", "--format=iife",
                        "--global-name=BDCore", "--target=chrome100", "--charset=utf8",
                        "--legal-comments=eof", "--banner:js=" + header,
                        "--outfile=" + str(ASSETS / "braccato.js")], cwd=root, check=True)
        for style in ("variables.css", "lyrics.css", "instrumental.css", "image-highlights.css", "stage.css"):
            (ASSETS / style).write_bytes((dist / "styles" / style).read_bytes())


if __name__ == "__main__":
    main()
