package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val POSTERS = "Lcom/localob/messaging/app/poster/Posters;"

@Suppress("unused")
val hideWallpaper = bytecodePatch(
    name = "Hide conversation wallpaper locally",
    description = "Adds a per-conversation switch to use the plain backdrop. Does not delete wallpaper or change sync.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    execute {
        val chatView = mutableClassDefBy(VIEW)
        val body = chatView.methods.singleOrNull { it.name == "ConversationViewBody\$lambda\$92\$4\$0\$1\$1\$5" }
            ?: throw PatchException("Transcript renderer not found")
        val code = body.implementation ?: throw PatchException("Transcript renderer has no code")
        code.oneCall(POSTERS, "TranscriptBackground")
        val start = code.instructions.firstOrNull() as? TwoRegisterInstruction
        val render = code.oneCall("Landroidx/compose/ui/platform/CompositionLocalsKt;", "getLocalLayoutDirection")
        checked(code.registerCount == 61 && body.parameterTypes.getOrNull(1) == "Ljava/lang/String;" &&
            body.parameterTypes.getOrNull(4) == SETTINGS_CHAT && render == 39 &&
            start?.opcode == Opcode.MOVE_OBJECT_FROM16 && start.registerA == 0 && start.registerB == 34,
            "transcript's nullable wallpaper display value")
        // The stock renderer uses this nullable value for both the backdrop treatment and wallpaper.
        // A branch lands on this instruction. Keep its slot (and label) and add the hook after it,
        // or the jump would skip the hook.
        code.replaceInstruction(render, BuilderInstruction10x(Opcode.NOP))
        body.addInstructions(render + 1, """
            move-object/from16 v3, p4
            invoke-static {v0, v3}, $DISPLAY_SETTINGS->wallpaperFor(Ljava/lang/String;$SETTINGS_CHAT)Ljava/lang/String;
            move-result-object v0
            invoke-static {}, Landroidx/compose/ui/platform/CompositionLocalsKt;->getLocalLayoutDirection()Landroidx/compose/runtime/ProvidableCompositionLocal;
        """)
        mutableClassDefBy(CHAT_SETTINGS_SCREEN).addChatSetting("wallpaperRow")
    }
}
