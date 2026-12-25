package lol.stag.ob

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val POSTERS = "Lcom/localob/messaging/app/poster/Posters;"

@Suppress("unused")
val hideWallpaper = bytecodePatch(
    name = "Hide conversation wallpaper locally",
    description = "Uses the ordinary unwallpapered transcript without deleting wallpaper or changing sync.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        val chatView = mutableClassDefBy(VIEW)
        val body = chatView.methods.singleOrNull { it.name == "ConversationViewBody\$lambda\$92\$4\$0\$1\$1\$5" }
            ?: throw PatchException("Transcript renderer not found")
        val code = body.implementation ?: throw PatchException("Transcript renderer has no code")
        code.oneCall(POSTERS, "TranscriptBackground")
        val start = code.instructions.firstOrNull() as? TwoRegisterInstruction
        checked(code.registerCount == 61 && body.parameterTypes.getOrNull(1) == "Ljava/lang/String;" &&
            start?.opcode == Opcode.MOVE_OBJECT_FROM16 && start.registerA == 0 && start.registerB == 34,
            "transcript's nullable wallpaper display value")
        // Stock uses the same nullable value to pick the backdrop/blur treatment and draw wallpaper.
        code.replaceInstruction(0, BuilderInstruction11n(Opcode.CONST_4, 0, 0))
    }
}
