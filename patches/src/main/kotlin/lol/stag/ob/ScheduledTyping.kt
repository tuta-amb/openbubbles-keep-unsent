package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SCHEDULE_VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val SCHEDULE_INFO = "Lcom/localob/messaging/app/messaging/ScheduledHeaderInfo;"

@Suppress("unused")
val scheduledTyping = bytecodePatch(
    name = "Add a typing prelude to scheduled sends",
    description = "Opt in per queued iMessage to a best-effort typing prelude without changing Send Later.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    extendWith("manual-prelude.mpe")
    execute {
        val header = mutableClassDefBy(SCHEDULE_VIEW).methods.singleOrNull { it.name == "ScheduledHeader" }
            ?: throw PatchException("Scheduled message header not found")
        val code = header.implementation ?: throw PatchException("Scheduled message header has no body")
        val anchor = code.oneCall(SCHEDULE_VIEW, "ScheduledHeader\$lambda\$1")
        val at = anchor - 4
        val call = code.instructions[at] as? Instruction35c
        val method = call?.reference as? MethodReference
        val following = (code.instructions[at + 1] as? ReferenceInstruction)?.reference as? MethodReference
        checked(code.registerCount == 47 && header.parameterTypes.firstOrNull() == SCHEDULE_INFO &&
            at == 421 && call?.registerC == 4 && method?.name == "endNode" &&
            following?.name == "sourceInformationMarkerEnd", "scheduled header column footer")
        header.addInstructions(at, """
            move-object/from16 v5, p0
            invoke-static {v5, v4}, Llol/stag/ob/runtime/ScheduledTyping;->compose($SCHEDULE_INFO$SETTINGS_COMPOSER)V
        """)
    }
}
