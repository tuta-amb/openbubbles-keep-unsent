package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val PICKER = "Lcom/localob/messaging/app/messaging/composer/AttachmentPickerOverlay_androidKt;"
private const val STATE = "Lcom/localob/messaging/app/messaging/composer/MessageComposerState;"
private const val FN0 = "Lkotlin/jvm/functions/Function0;"
private const val PIN = "Llol/stag/ob/runtime/ManualPin;"
private const val GPS_WRITER = "Lcom/localob/messaging/app/messaging/CurrentLocationKt\$writeLocationVcf\$2;"

@Suppress("unused")
val manualLocation = bytecodePatch(
    name = "Send a chosen map pin",
    description = "Adds manual coordinates to the Location attachment, and sends GPS locations under Apple's file name. Live sharing is unchanged.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-pin.mpe")
    execute {
        val picker = mutableClassDefBy(PICKER).methods.singleOrNull { it.name == "PlatformAttachmentOptions" }
            ?: throw PatchException("Location attachment picker not found")
        val impl = picker.implementation ?: throw PatchException("Location picker has no code")
        val title = impl.instructions.indices.singleOrNull { i ->
            val insn = impl.instructions[i]
            insn.opcode == Opcode.CONST_STRING &&
                (insn as OneRegisterInstruction).registerA == 27 &&
                ((insn as ReferenceInstruction).reference as? StringReference)?.string == "Location"
        } ?: throw PatchException("Cannot locate the stock Location action")
        val choice = impl.instructions[title - 3] as? OneRegisterInstruction
        checked(impl.registerCount == 38 && picker.parameterTypes.take(2) == listOf(STATE, FN0) &&
            choice?.opcode == Opcode.CHECK_CAST && choice.registerA == 30 &&
            (choice as ReferenceInstruction).reference.toString() == FN0 &&
            impl.instructions[title - 1].opcode == Opcode.NEW_INSTANCE, "Location action registers")

        // Before creating the native Location option, wrap only its click handler.
        // v28 holds the icon; preserve it in the not-yet-initialized constructor-mask slot.
        picker.addInstructions(title - 1, """
            move-object/from16 v31, v28
            move-object/from16 v26, v15
            move-object/from16 v27, p0
            move-object/from16 v28, p1
            move-object/from16 v29, v30
            invoke-static/range {v26 .. v29}, $PIN->wrap(Landroid/content/Context;$STATE$FN0$FN0)$FN0
            move-result-object v30
            move-object/from16 v28, v31
        """)
        useAppleLocationName()
    }
}

/** Renames the file a GPS send is about to write. */
private fun BytecodePatchContext.useAppleLocationName() {
    val write = mutableClassDefBy(GPS_WRITER).methods.singleOrNull { it.name == "invokeSuspend" }
        ?: throw PatchException("GPS location writer not found")
    val impl = write.implementation ?: throw PatchException("GPS location writer has no code")
    val file = impl.instructions.indices.singleOrNull { i ->
        val ref = (impl.instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
        ref?.definingClass == "Ljava/io/File;" && ref.name == "<init>"
    } ?: throw PatchException("GPS location file not found")
    val register = (impl.instructions[file] as? Instruction35c)?.registerC
    checked(register != null && register < 16, "GPS location file register")
    write.addInstructions(file + 1, """
        invoke-static {v$register}, $PIN->currentLocationFile(Ljava/io/File;)Ljava/io/File;
        move-result-object v$register
    """)
}
