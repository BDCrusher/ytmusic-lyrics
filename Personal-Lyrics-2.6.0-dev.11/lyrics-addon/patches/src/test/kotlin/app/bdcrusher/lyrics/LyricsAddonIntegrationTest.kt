package app.bdcrusher.lyrics

import app.morphe.patcher.Patcher
import app.morphe.patcher.PatcherConfig
import app.morphe.patcher.dex.SdkDexVerifier
import app.morphe.patcher.patch.loadPatchesFromJar
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.CleanupMode
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

class LyricsAddonIntegrationTest {
    @TempDir(cleanup = CleanupMode.NEVER)
    lateinit var workspace: File

    @Test
    fun `official Music defaults and lyrics add-on apply in either source order`() {
        val official = System.getProperty("officialBundle")?.let(::File)
        val apk = System.getProperty("originalApk")?.let(::File)
        assumeTrue(official != null && apk != null, "Pass -PofficialBundle and -PoriginalApk")
        val targetVersion = requireNotNull(System.getProperty("targetVersion")) { "Pass -PtargetVersion" }
        val targetVersionCode = requireNotNull(System.getProperty("targetVersionCode")) { "Pass -PtargetVersionCode" }.toLong()
        val addon = File(requireNotNull(System.getProperty("addonBundle")))
        val sdk = File(requireNotNull(System.getenv("ANDROID_HOME")))
        ZipFile(addon).use {
            assertTrue(it.entries().asSequence().none { entry ->
                entry.name.startsWith("app/morphe/") ||
                    (entry.name.endsWith(".mpe") && entry.name != "bdcrusher-lyrics/renderer.mpe")
            }, "The add-on must not ship any Morphe classes or extensions")
        }
        for ((index, order) in listOf(listOf(official!!, addon), listOf(addon, official)).withIndex()) {
            val loaded = loadPatchesFromJar(order.toSet())
            val selected = loaded.filter { patch ->
                patch.default && patch.compatibility?.any {
                    it.packageName == "com.google.android.apps.youtube.music" && it.supports(targetVersion, targetVersionCode)
                } == true
            }.toSet()
            assertEquals(1, selected.count { it.name == "BDCrusher Lyrics" })
            assertEquals(1, selected.count { it.name == "Third-party lyrics" })
            println("Tested target $targetVersion/$targetVersionCode, source order ${order.map { it.name }} selected ${selected.size} patches")
            Patcher(PatcherConfig(apk!!, workspace.resolve("order-$index"), verifier = SdkDexVerifier(sdk))).use { patcher ->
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
}
