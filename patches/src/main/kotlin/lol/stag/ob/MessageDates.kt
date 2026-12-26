package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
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
        delivery.addStatusLineTap()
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

/** Makes the "Delivered"/"Read" line itself tappable, for messages whose bubble tap opens something else. */
private fun MutableMethod.addStatusLineTap() {
    val code = implementation ?: throw PatchException("Missing outgoing details body")
    val start = code.oneCall("Landroidx/compose/runtime/Composer;", "startRestartGroup")
    val animation = code.oneCall("Landroidx/compose/animation/AnimatedVisibilityKt;", "AnimatedVisibility")
    val scopes = code.instructions.indices.filter { index ->
        ((code.instructions[index] as? ReferenceInstruction)?.reference as? MethodReference)?.name == "endRestartGroup"
    }.map { it + 3 }
    // v0 and v1 are the stock copies of (message, expanded); p1 (v23) is never overwritten.
    checked(code.registerCount == 26 && start < animation && scopes.size == 2 &&
        scopes.all { it > animation && code.instructions[it].opcode == Opcode.NEW_INSTANCE } &&
        (code.instructions[animation] as? RegisterRangeInstruction)?.startRegister == 4,
        "status line layout")
    // Highest index first, so the earlier ones stay valid.
    // The recompose lambdas must capture the caller's value, not the flipped one.
    scopes.reversed().forEach { addInstructions(it, "move/from16 v1, p1") }
    // Fill AnimatedVisibility's modifier (v5) and clear its "use the default" bit.
    addInstructions(animation, """
        sget-object v14, Landroidx/compose/ui/Modifier;->Companion:Landroidx/compose/ui/Modifier${'$'}Companion;
        const/16 v15, 0x0
        const/16 v16, 0x0
        const/16 v17, 0x0
        const/16 v18, 0x0
        invoke-static {v0}, $DATES->toggle($DOMAIN_MSG)Lkotlin/jvm/functions/Function0;
        move-result-object v19
        const/16 v20, 0xf
        const/16 v21, 0x0
        invoke-static/range {v14 .. v21}, Landroidx/compose/foundation/ClickableKt;->clickable-oSLSa3U${'$'}default(Landroidx/compose/ui/Modifier;ZLjava/lang/String;Landroidx/compose/ui/semantics/Role;Landroidx/compose/foundation/interaction/MutableInteractionSource;Lkotlin/jvm/functions/Function0;ILjava/lang/Object;)Landroidx/compose/ui/Modifier;
        move-result-object v5
        const/16 v12, 0x10
    """)
    addInstructions(start + 2, """
        invoke-static {v0, v1}, $DATES->expanded(${DOMAIN_MSG}Z)Z
        move-result v1
    """)
}
