package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val MESSAGE = "Lcom/localob/messaging/backend/domain/Message;"
private const val COMPANION = "Lcom/localob/messaging/backend/domain/Message\$Companion;"
private const val INSTANT = "Lkotlinx/datetime/Instant;"

@Suppress("unused")
val editUnsendOld = bytecodePatch(
    name = "Edit or unsend old messages",
    description = "Offers Edit and Unsend on your own messages of any age, past the stock " +
        "15-minute edit and 2-minute unsend windows. Whether the recipient applies a late " +
        "edit or unsend is up to their client.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        val methods = mutableClassDefBy(MESSAGE).methods
        // canEdit/canUnsend are the only age gate: the overlay menu asks them, and the
        // edit/unsend send paths do not re-check the window. Each body is
        // isFromMe == true && now - timestamp < WINDOW, so returning the isFromMe
        // comparison in place of the first branch drops only the age check.
        for ((name, window) in listOf(
            "canEdit" to "access\$getEDIT_WINDOW\$p",
            "canUnsend" to "access\$getUNSEND_WINDOW\$p",
        )) {
            val method = methods.singleOrNull {
                it.name == name && it.parameterTypes == listOf(INSTANT) && it.returnType == "Z"
            } ?: throw PatchException("$name not found")
            val code = method.implementation ?: throw PatchException("$name has no code")
            code.oneCall(COMPANION, window)
            val branch = code.instructions[9]
            val next = (code.instructions[10] as? ReferenceInstruction)?.reference as? MethodReference
            checked(code.registerCount == 6 && branch.opcode == Opcode.IF_EQZ &&
                (branch as OneRegisterInstruction).registerA == 0 &&
                next?.definingClass == MESSAGE && next.name == "getTimestamp",
                "$name age gate")
            code.replaceInstruction(9, BuilderInstruction11x(Opcode.RETURN, 0))
        }
    }
}
