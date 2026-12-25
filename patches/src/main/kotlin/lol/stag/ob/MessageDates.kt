package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val TRANSCRIPT = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val DOMAIN_MSG = "Lcom/localob/messaging/backend/domain/Message;"
private const val STRING = "Ljava/lang/String;"
private const val DATES = "Llol/stag/ob/runtime/MessageDates;"

@Suppress("unused")
val messageDates = bytecodePatch(
    name = "Show all known message timestamps",
    description = "In tap details, shows the stored sent, delivered and read dates that are actually known.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-dates.mpe")
    execute {
        val screen = mutableClassDefBy(TRANSCRIPT)
        val delivery = screen.methods.singleOrNull { it.name == "DeliveryStatusText" }
            ?: throw PatchException("Outgoing message details not found")
        val outgoing = delivery.implementation ?: throw PatchException("Missing outgoing details body")
        val join = outgoing.instructions.indices.singleOrNull { index ->
            val op = outgoing.instructions[index]
            op.opcode == Opcode.CONST && (op as? NarrowLiteralInstruction)?.narrowLiteral == 1532345818 &&
                (op as? OneRegisterInstruction)?.registerA == 4
        } ?: throw PatchException("Outgoing label join not found")
        checked(delivery.parameterTypes.take(2) == listOf(DOMAIN_MSG, "Z"), "message and expanded status parameters")
        // Replace the target instruction, rather than inserting ahead of its branch labels.
        val formatter = ImmutableMethodReference(DATES, "outgoing", listOf(DOMAIN_MSG, "Z", STRING), STRING)
        outgoing.replaceInstruction(join, BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 0, 1, 3, 0, 0, formatter))
        delivery.addInstructions(join + 1, """
            move-result-object v3
            const v4, 1532345818
        """)
        val received = screen.methods.singleOrNull { it.name == "ReceivedStatusText" }
            ?: throw PatchException("Incoming message details not found")
        val incoming = received.implementation ?: throw PatchException("Missing incoming details body")
        val label = incoming.oneCall("Ljava/lang/StringBuilder;", "toString")
        checked(incoming.instructions[label + 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
            (incoming.instructions[label + 1] as? OneRegisterInstruction)?.registerA == 2 &&
            received.parameterTypes.first() == DOMAIN_MSG, "incoming timestamp label")
        received.addInstructions(label + 2, """
            invoke-static {v0, v2}, $DATES->incoming($DOMAIN_MSG$STRING)$STRING
            move-result-object v2
        """)
    }
}
