package lol.stag.ob

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22b
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction20t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22b
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CHAT_VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val COLOR_SCHEME = "Landroidx/compose/material3/ColorScheme;"

@Suppress("unused")
val keepUnsent = bytecodePatch(
    name = "Keep incoming unsent messages",
    description = "Shows received content next to an unsent marker, when the content still exists locally.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        val methods = mutableClassDefBy(CHAT_VIEW).methods
        val bubble = methods.singleOrNull { it.name == "MessageBubble-4u75S8o" }?.implementation
            ?: throw PatchException("Message bubble not found")
        val caption = bubble.oneCall(CHAT_VIEW, "UnsentPartCaption")
        val captionCall = bubble.instructions[caption] as? Instruction35c
            ?: throw PatchException("Unexpected caption call layout")
        val fromMe = captionCall.registerC
        checked(captionCall.opcode == Opcode.INVOKE_STATIC && captionCall.registerCount == 4 && fromMe == 5,
            "incoming/outgoing caption register")

        // The route to the normal renderer is the target of the retracted-parts branch.
        val branch = (caption - 8..caption - 1).singleOrNull { index ->
            bubble.instructions[index].opcode == Opcode.IF_EQZ &&
                (bubble.instructions[index] as OneRegisterInstruction).registerA == captionCall.registerF
        } ?: throw PatchException("Cannot identify the normal part-rendering branch")
        val address = bubble.instructions[branch].location.codeAddress +
            (bubble.instructions[branch] as OffsetInstruction).codeOffset
        val normalIndex = bubble.instructions.indexOfFirst { it.location.codeAddress == address }
        checked(normalIndex > caption + 4, "normal renderer target")
        val indexIncrement = bubble.instructions[branch - 10] as? Instruction22b
        checked(indexIncrement?.opcode == Opcode.ADD_INT_LIT8 && indexIncrement.registerA == 52 &&
            indexIncrement.registerB == 6 && indexIncrement.narrowLiteral == 1, "message part index registers")
        for (i in caption + 1..caption + 2) {
            val ref = (bubble.instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
            checked(ref?.definingClass == COMPOSER && ref.name == "endReplaceGroup", "Compose group balance")
        }

        // The caption has closed its inner group. Incoming parts also render normally inside the
        // still-open outer group. Restore the iterator index that was reused for the caption sender.
        val normal = bubble.newLabelForIndex(normalIndex)
        val outgoing = bubble.newLabelForIndex(caption + 2)
        bubble.addInstruction(caption + 2, BuilderInstruction21t(Opcode.IF_NEZ, fromMe, outgoing))
        bubble.addInstruction(caption + 3, BuilderInstruction22b(Opcode.ADD_INT_LIT8, 6, 52, -1))
        bubble.addInstruction(caption + 4, BuilderInstruction20t(Opcode.GOTO_16, normal))

        // Use Material's error color for incoming captions; preserve the stock outgoing color.
        val style = methods.singleOrNull { it.name == "UnsentPartCaption" }?.implementation
            ?: throw PatchException("Caption style not found")
        val outline = style.oneCall(COLOR_SCHEME, "getOutline-0d7_KjU")
        val errorColors = classDefBy(COLOR_SCHEME).methods.filter { it.name.startsWith("getError-") &&
            it.parameterTypes.isEmpty() && it.returnType == "J" }
        val errorColor = errorColors.singleOrNull() ?: throw PatchException("Theme error color not found")
        val outlineCall = style.instructions[outline] as? Instruction35c
            ?: throw PatchException("Unexpected theme color register layout")
        val colorReg = (style.instructions[outline + 1] as? OneRegisterInstruction)?.registerA
            ?: throw PatchException("Expected wide color result")
        checked(style.instructions[outline + 1].opcode == Opcode.MOVE_RESULT_WIDE &&
            style.registerCount == 34 && outlineCall.registerC == 5 && colorReg == 5,
            "theme error color destination")
        val senderFlag = style.instructions.first() as? TwoRegisterInstruction
        checked(senderFlag?.opcode == Opcode.MOVE_FROM16 && senderFlag.registerA == 0 &&
            senderFlag.registerB == 30, "caption sender flag")
        val override = style.oneCall("Lcom/localob/messaging/app/messaging/TranscriptLabelsKt;", "transcriptLabelColor-Iv8Zu3U")
        val finalColorReg = (style.instructions[override + 1] as? OneRegisterInstruction)?.registerA
            ?: throw PatchException("Expected wallpaper-adjusted color result")
        checked(override == outline + 2 && finalColorReg == 6 &&
            style.instructions[override + 1].opcode == Opcode.MOVE_RESULT_WIDE, "warning tint output")
        val stockColor = style.newLabelForIndex(outline)
        val useColor = style.newLabelForIndex(override + 2)
        // Do not skip the stock label-color composable: it owns groups in the parent composition.
        // Save the selected color across its call, then force it only for incoming captions.
        style.addInstruction(override + 2, BuilderInstruction21t(Opcode.IF_NEZ, 0, useColor))
        style.addInstruction(override + 3, BuilderInstruction12x(Opcode.MOVE_WIDE, finalColorReg, 10))
        style.addInstruction(override, BuilderInstruction12x(Opcode.MOVE_WIDE, 10, colorReg))
        val saveColor = style.newLabelForIndex(override)
        style.addInstruction(outline, BuilderInstruction21t(Opcode.IF_NEZ, 0, stockColor))
        style.addInstruction(outline + 1, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 5, 0, 0, 0, 0, errorColor))
        style.addInstruction(outline + 2, BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, colorReg))
        style.addInstruction(outline + 3, BuilderInstruction20t(Opcode.GOTO_16, saveColor))
    }
}
