package app.morphe.patches.music.layout.lyrics

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.dex.SdkDexVerifier
import app.morphe.patcher.patch.loadPatchesFromJar
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.CleanupMode
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsApkTest {
    // The Windows worker may still hold mapped DEX files during JUnit cleanup.
    @TempDir(cleanup = CleanupMode.NEVER)
    lateinit var workspace: File

    @Test
    fun `the packaged lyrics-only patch applies to the original APK`() {
        val apkPath = System.getProperty("lyricsApk")
        assumeTrue(apkPath != null, "Pass -PlyricsApk with the verified original APK")
        val apk = File(requireNotNull(apkPath))
        ZipFile(apk).use { assertNull(it.getEntry("MORPHE_BRANDING.TXT")) }
        val sdk = File(requireNotNull(System.getenv("ANDROID_HOME")))
        val bundle = File(requireNotNull(System.getProperty("lyricsBundle")))
        val selected = loadPatchesFromJar(setOf(bundle))
        assertEquals(listOf("BDCrusher Lyrics"), selected.map { it.name })
        assertEquals(listOf("9.49.53"), selected.single().compatibility!!.single().targets.map { it.version })
        Patcher(PatcherConfig(apk, workspace, verifier = SdkDexVerifier(sdk))).use { patcher ->
            patcher += selected
            runBlocking {
                patcher().collect { result ->
                    result.exception?.let { throw AssertionError(result.patch.toString(), it) }
                }
            }
            patcher.get()
        }
    }
}
