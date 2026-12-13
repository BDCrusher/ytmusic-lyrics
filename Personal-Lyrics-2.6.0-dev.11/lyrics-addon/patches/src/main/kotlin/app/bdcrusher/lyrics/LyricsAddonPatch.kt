package app.bdcrusher.lyrics

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.SupportedAbi
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val VIDEO = "Lapp/morphe/extension/music/shared/VideoInformation;"
private const val PANEL = "Lapp/morphe/extension/music/patches/lyrics/ui/LyricsPanelView;"
private const val INSTALLER = "Lapp/morphe/extension/music/patches/lyrics/ui/LyricsPanelInstaller;"
private const val MANAGER = "Lapp/morphe/extension/music/patches/lyrics/LyricsManager;"
private const val RENDERER = "Lapp/bdcrusher/lyrics/renderer/RestoredLyrics;"
private const val FRAME_LAYOUT = "Landroid/widget/FrameLayout;"
private const val EXACT = "bdcrusherSeekToLyric"

val lyricsAddon = patch(
    name = "BDCrusher Lyrics",
    description = "Adds the Better Lyrics renderer. Keep official Third-party lyrics enabled.",
) {
    compatibleWith(Compatibility(
        name = "YouTube Music",
        packageName = "com.google.android.apps.youtube.music",
        apkFileType = ApkFileType.APK_REQUIRED,
        signatures = setOf(
            "6a2f65ec694a6a632acdcb5080912a565f903d4b8d83f0eb8e44fbdf2660d8e1",
            "a2a1ad7ba7f41dfca4514e2afeb90691719af6d0fdbed4b09bbf0ed897701ceb",
        ),
        targets = listOf(
            AppTarget(
                version = "9.50.51",
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 95051240),
                minSdk = 28,
                isExperimental = true,
            ),
            AppTarget(
                version = "9.49.53",
                versionCodes = mapOf(SupportedAbi.ARM64_V8A to 94953240),
                minSdk = 28,
                isExperimental = true,
            ),
        ),
    ))

    extendWith(java.util.function.Supplier {
        object {}.javaClass.getResourceAsStream("/bdcrusher-lyrics/renderer.mpe")
            ?: throw PatchException("The Better Lyrics runtime is missing from the add-on.")
    })
    execute {
        for (asset in listOf("index.html", "renderer.js", "braccato.js", "stage.css", "variables.css", "lyrics.css",
            "instrumental.css", "image-highlights.css", "host.css", "Satoshi-Variable.woff2", "NOTICE.txt")) {
            val target = resourceFile("assets/bdcrusher-lyrics/$asset", false)
            target.parentFile.mkdirs()
            val resource = object {}.javaClass.getResourceAsStream("/bdcrusher-lyrics/$asset")
                ?: throw PatchException("The Better Lyrics asset $asset is missing.")
            resource.use { input -> target.outputStream().use(input::copyTo) }
        }
    }

    // Every execute phase has finished when finalizers run, regardless of source order.
    finalize {
        val nativeHook = classDefByOrNull { clazz ->
            !clazz.type.startsWith("Lapp/morphe/extension/") && clazz.methods.any { method ->
                method.implementation?.instructions?.any { instruction ->
                    instruction.getReference<MethodReference>()?.let {
                        it.definingClass == INSTALLER && it.name == "onTabSelected"
                    } == true
                } == true
            }
        }
        if (nativeHook == null) {
            throw PatchException("Enable official Morphe Third-party lyrics with this add-on.")
        }
        val panel = mutableClassDefBy(PANEL)
        val display = panel.methods.singleOrNull {
            it.name == "showLyrics" && it.parameterTypes.map(CharSequence::toString) ==
                listOf("Lapp/morphe/extension/music/patches/lyrics/model/Lyrics;")
        } ?: throw PatchException("Unsupported Morphe lyrics display contract.")
        display.addInstructions(0, """
            invoke-static/range {p0 .. p1}, Lapp/bdcrusher/lyrics/renderer/RestoredLyrics;->show(Landroid/view/ViewGroup;Ljava/lang/Object;)V
        """)
        if (panel.superclass != FRAME_LAYOUT || panel.methods.any { it.name == "drawChild" }) {
            throw PatchException("Unsupported Morphe lyrics panel drawing contract.")
        }
        val drawChild = ImmutableMethod(
            PANEL, "drawChild",
            listOf("Landroid/graphics/Canvas;", "Landroid/view/View;", "J").map {
                ImmutableMethodParameter(it, null, null)
            },
            "Z", AccessFlags.PROTECTED.value, null, null,
            ImmutableMethodImplementation(6, emptyList(), emptyList(), emptyList()),
        ).toMutable()
        drawChild.addInstructions(0, """
            invoke-static {p0, p2}, $RENDERER->drawNativeChild(Landroid/view/ViewGroup;Landroid/view/View;)Z
            move-result v0
            if-nez v0, :native_draw
            return v0

            :native_draw
            invoke-super/range {p0 .. p4}, $FRAME_LAYOUT->drawChild(Landroid/graphics/Canvas;Landroid/view/View;J)Z
            move-result v0
            return v0
        """)
        panel.methods.add(drawChild)

        val playback = mutableClassDefBy(MANAGER).methods.singleOrNull {
            it.name == "notifyPlaybackStateChanged" && it.parameterTypes.isEmpty() && it.returnType == "V"
        } ?: throw PatchException("Unsupported Morphe lyrics playback-state contract.")
        playback.addInstructions(0, "invoke-static {}, $RENDERER->playbackChanged()V")

        val click = panel.methods.singleOrNull {
            it.name == "seekToLyricsTime" && it.parameterTypes.map(CharSequence::toString) == listOf("J", "I")
        } ?: throw PatchException("Unsupported Morphe lyrics seek contract. Use the official bundle listed for your APK.")
        val video = mutableClassDefBy(VIDEO)
        val original = video.methods.single { it.name == "seekTo" && it.parameterTypes == listOf("J") }
        val exact = ImmutableMethod(
            VIDEO, EXACT, original.parameters, "Z", original.accessFlags,
            original.annotations, original.hiddenApiRestrictions, original.implementation,
        ).toMutable()
        val code = exact.implementation!!
        val endSentinel = code.instructions.withIndex().singleOrNull { (_, instruction) ->
            instruction.opcode == Opcode.CONST_WIDE_32 &&
                (instruction as NarrowLiteralInstruction).narrowLiteral == Int.MAX_VALUE
        } ?: throw PatchException("Unsupported Morphe end-of-track seek contract.")
        val target = (endSentinel.value as OneRegisterInstruction).registerA
        code.replaceInstruction(endSentinel.index, BuilderInstruction12x(Opcode.MOVE_WIDE, target, code.registerCount - 2))

        val clickCode = click.implementation!!
        val exit = clickCode.instructions.first().getReference<MethodReference>()
        val seek = clickCode.instructions.withIndex().singleOrNull { (_, instruction) ->
            instruction.getReference<MethodReference>()?.let { it.definingClass == VIDEO && it.name == "seekTo" } == true
        } ?: throw PatchException("Unsupported Morphe lyrics tap contract.")
        val invoke = seek.value as? BuilderInstruction35c
            ?: throw PatchException("Unsupported Morphe tap register layout.")
        val success = clickCode.instructions.getOrNull(seek.index + 2) as? BuilderInstruction21t
            ?: throw PatchException("Unsupported Morphe tap result contract.")
        if (exit?.name != "exitBrowsing" || success.opcode != Opcode.IF_NEZ ||
            success.target.location.index <= seek.index + 3
        ) throw PatchException("Unsupported Morphe tap control flow.")

        // Keep the existing failure logging. Return from its fall-through path, and move
        // exitBrowsing into the branch taken only when the player accepted the seek.
        val successIndex = success.target.location.index
        click.addInstructions(successIndex, "return-void")
        click.addInstructions(successIndex + 1, "invoke-direct {p0}, $PANEL->exitBrowsing()V")
        val afterReturn = clickCode.instructions[successIndex + 1].location.addNewLabel()
        clickCode.replaceInstruction(seek.index + 2, BuilderInstruction21t(Opcode.IF_NEZ, success.registerA, afterReturn))
        clickCode.replaceInstruction(seek.index, BuilderInstruction35c(
            Opcode.INVOKE_STATIC, invoke.registerCount, invoke.registerC, invoke.registerD,
            invoke.registerE, invoke.registerF, invoke.registerG,
            ImmutableMethodReference(VIDEO, EXACT, listOf("J"), "Z"),
        ))
        click.removeInstruction(0)
        video.methods.add(exact)
    }
}
