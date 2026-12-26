package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22b
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction20t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction22b
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CHAT_VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val TINT = "Llol/stag/ob/runtime/UnsentTint;"
private const val THEME = "Lcom/localob/messaging/app/theme/MessagingThemeKt;"
private const val FUNCTION2 = "Lkotlin/jvm/functions/Function2;"

@Suppress("unused")
val keepUnsent = bytecodePatch(
    name = "Keep incoming unsent messages",
    description = "Keeps received content next to an unsent marker, with a red bubble, when the content still exists locally.",
    default = false,
) {
    compatibleWith(openBubbles)
    // Stock bug fix carried by the patch every build enables.
    dependsOn(threadStarterFallback)
    extendWith("manual-unsent.mpe")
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

        // Keep the caption in its stock color and paint the kept bubble red instead.
        val check = (0 until caption).lastOrNull { i ->
            val ref = (bubble.instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
            ref?.definingClass == "Ljava/util/Set;" && ref.name == "contains"
        } ?: throw PatchException("Retracted part check not found")
        val contains = bubble.instructions[check] as? Instruction35c
            ?: throw PatchException("Unexpected retracted part check")
        checked(caption - check < 12 && contains.registerCount == 2, "retracted part check")
        bubble.replaceInstruction(check, BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, contains.registerC,
            contains.registerD, fromMe, 0, 0,
            ImmutableMethodReference(TINT, "contains", listOf("Ljava/util/Set;", "Ljava/lang/Object;", "Z"), "Z")))

        val boxes = bubble.instructions.indices.filter { i ->
            val ref = (bubble.instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
            ref?.definingClass == CHAT_VIEW && ref.name == "SwipeToReplyBox"
        }
        checked(boxes.size == 2, "message part containers")
        for (box in boxes.reversed()) {
            val cast = (box - 1 downTo box - 20).firstOrNull { i ->
                val instruction = bubble.instructions[i]
                instruction.opcode == Opcode.CHECK_CAST &&
                    (instruction as ReferenceInstruction).reference.toString() == FUNCTION2
            } ?: throw PatchException("Message part content not found")
            val content = (bubble.instructions[cast] as OneRegisterInstruction).registerA
            checked(content < 16, "message part content register")
            bubble.addInstruction(cast + 1, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, content, 0, 0, 0, 0,
                ImmutableMethodReference(TINT, "wrap", listOf(FUNCTION2), FUNCTION2)))
            bubble.addInstruction(cast + 2, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, content))
        }

        val fill = mutableClassDefBy(THEME).methods.singleOrNull { it.name == "bubbleFillColor" }?.implementation
            ?: throw PatchException("Bubble color not found")
        val end = fill.instructions.indices.singleOrNull { fill.instructions[it].opcode == Opcode.RETURN_WIDE }
            ?: throw PatchException("Unexpected bubble color returns")
        val color = (fill.instructions[end] as OneRegisterInstruction).registerA
        checked(fill.registerCount == 8 && color == 3, "bubble color registers")
        // v5 is the Composer parameter.
        fill.addInstruction(end, BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, color, color + 1, 5, 0, 0,
            ImmutableMethodReference(TINT, "fill", listOf("J", COMPOSER), "J")))
        fill.addInstruction(end + 1, BuilderInstruction11x(Opcode.MOVE_RESULT_WIDE, color))
    }
}
