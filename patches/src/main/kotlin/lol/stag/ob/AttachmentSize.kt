package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val ATTACHMENT = "Lcom/localob/messaging/backend/domain/Attachment;"
private const val SIZE_LABEL = "Llol/stag/ob/runtime/SizeLabel;"

/*
 * Every message attachment already records its size. Stock only shows a size once the file is on the
 * phone, read from the file, so add the recorded one to the two subtitles shown before that.
 */
@Suppress("unused")
val attachmentSize = bytecodePatch(
    name = "Show attachment size before download",
    description = "Adds the file size to an attachment's Tap to download and Tap to retry lines.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-sizelabel.mpe")
    execute {
        val label = mutableClassDefBy(VIEW).methods.singleOrNull { it.name == "AttachmentLabel" }
            ?: throw PatchException("Attachment label not found")
        val code = label.implementation ?: throw PatchException("Attachment label has no code")
        // Attachment, three flags, composer and two ints: seven one-word parameters.
        val attachment = code.registerCount - 7
        checked(label.parameterTypes.size == 7 && label.parameterTypes.first().toString() == ATTACHMENT &&
            code.instructions.none { it.opcode.setsRegister() && (it as OneRegisterInstruction).registerA == attachment },
            "attachment label parameters")
        mapOf("Tap to download" to "download", "Tap to retry" to "retry").forEach { (text, helper) ->
            val at = code.instructions.indices.singleOrNull { index ->
                ((code.instructions[index] as? ReferenceInstruction)?.reference as? StringReference)?.string == text
            } ?: throw PatchException("Expected one $text line")
            val register = (code.instructions[at] as OneRegisterInstruction).registerA
            label.replaceInstruction(at,
                "invoke-static/range {p0 .. p0}, $SIZE_LABEL->$helper($ATTACHMENT)Ljava/lang/String;")
            label.addInstructions(at + 1, "move-result-object v$register")
        }
    }
}
