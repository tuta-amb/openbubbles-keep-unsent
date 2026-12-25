package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val RECEIPT_SENDER = "Lcom/localob/messaging/backend/rustpush/ReceiptSender;"
private const val CONVERSATION = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val DB_CHAT = "Lcom/localob/messaging/backend/db/Chat;"
private const val CHAT = "Lcom/localob/messaging/backend/domain/Chat;"
private const val MESSAGE = "Lcom/localob/messaging/backend/domain/Message;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val FN0 = "Lkotlin/jvm/functions/Function0;"
private const val FN3 = "Lkotlin/jvm/functions/Function3;"
private const val SCOPE = "Lkotlinx/coroutines/CoroutineScope;"
private const val MODES = "Llol/stag/ob/runtime/ReceiptModes;"
private const val EVENT = "Lcom/localob/messaging/backend/rust/MessageInst;"
private const val MANUAL = "Llol/stag/ob/runtime/ManualReceipt;"

@Suppress("unused")
val manualReceipts = bytecodePatch(
    name = "Send read receipts only on request",
    description = "Set a default or per-chat receipt mode, and send receipts manually on eligible received iMessages.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    extendWith("manual-receipt.mpe")
    execute {
        val senderType = mutableClassDefBy(RECEIPT_SENDER)
        val sender = senderType.methods.singleOrNull { it.name == "sendReadReceipt" }?.implementation
            ?: throw PatchException("Native receipt sender not found")
        val delivery = senderType.methods.singleOrNull { it.name == "markCertified" }
            ?: throw PatchException("Native delivery sender not found")
        val deliverCode = delivery.implementation ?: throw PatchException("Native delivery sender has no code")
        val context = deliverCode.oneCall(EVENT, "getCertifiedContext")
        val certifies = deliverCode.oneCall("Lcom/localob/messaging/backend/rust/Rust_bridge_androidKt;", "certifyDelivery")
        val contextResult = deliverCode.instructions.getOrNull(context + 1) as? OneRegisterInstruction
        val certifyCall = deliverCode.instructions[certifies] as? Instruction35c
        checked(deliverCode.registerCount == 30 && context == 107 && contextResult?.registerA == 10 &&
            contextResult.opcode == Opcode.MOVE_RESULT_OBJECT && certifyCall?.registerE == 2,
            "delivery notification flag after stock routing")
        delivery.addInstructions(context + 2, """
            move-object/from16 v11, p2
            invoke-static {v11, v5, v2, v10, v1}, $MANUAL->notifyDelivery($EVENT${DB_CHAT}ZLcom/localob/messaging/backend/rust/CertifiedContext;Lcom/localob/messaging/backend/rust/SharedPushStateHandle;)Z
            move-result v2
        """)

        val marker = mutableClassDefBy("Lcom/localob/messaging/backend/db/Chat${'$'}markRead${'$'}2;")
            .methods.singleOrNull { it.name == "invokeSuspend" }?.implementation
            ?: throw PatchException("Automatic read receipt selector not found")
        val autoRead = marker.oneCall(DB_CHAT, "getAutoSendReadReceipts")
        val native = marker.instructions[autoRead] as? Instruction35c
        checked(marker.registerCount == 9 && native?.registerCount == 1 && native.registerC == 4,
            "automatic read receipt selector")
        marker.replaceInstruction(autoRead, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 4, 0, 0, 0, 0,
            ImmutableMethodReference(MODES, "autoRead", listOf(DB_CHAT), "Ljava/lang/Boolean;")))

        mutableClassDefBy(SETTINGS_SCREEN).replaceGlobalReceiptRow()
        mutableClassDefBy(CHAT_SETTINGS_SCREEN).replaceChatReceiptRow()

        val from = sender.oneCall(DB_CHAT, "getDbLatestMessage")
        val to = sender.oneCall("Lcom/localob/messaging/backend/db/Message;", "getGuid") + 1
        val getLatest = sender.instructions[from] as? Instruction35c ?: throw PatchException("Latest GUID call changed")
        checked(getLatest.registerCount == 1 && getLatest.registerC == 2 && to - from == 7 &&
            sender.instructions[from + 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
            (sender.instructions[from + 1] as? OneRegisterInstruction)?.registerA == 3 &&
            sender.instructions[to + 1].opcode == Opcode.IF_NEZ, "native receipt cutoff slot")
        val hook = ImmutableMethodReference(MANUAL, "receiptGuid", listOf(DB_CHAT), "Ljava/lang/String;")
        sender.replaceInstruction(from, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 2, 0, 0, 0, 0, hook))
        for (i in from + 2..to) sender.replaceInstruction(i, BuilderInstruction10x(Opcode.NOP))

        val view = mutableClassDefBy(CONVERSATION)
        val bubble = view.methods.singleOrNull { it.name == "MessageBubble-4u75S8o" }
            ?: throw PatchException("Message bubble not found")
        val code = bubble.implementation ?: throw PatchException("Message bubble has no body")
        val tail = code.oneCall(CONVERSATION, "ThreadSeedReplyCount")
        val firstUnit = (code.instructions[tail + 1] as? ReferenceInstruction)?.reference as? FieldReference
        val markerEnd = (code.instructions[tail + 4] as? ReferenceInstruction)?.reference as? MethodReference
        checked(code.registerCount == 89 && bubble.parameterTypes.take(2) == listOf(CHAT, MESSAGE) &&
            firstUnit?.definingClass == "Lkotlin/Unit;" && markerEnd?.name == "sourceInformationMarkerEnd",
            "inline message receipt slot")
        // A branch lands on this instruction (messages without a reply count). Keep its slot and
        // label and add the buttons after it, or that path would jump over them.
        code.replaceInstruction(tail + 4, BuilderInstruction10x(Opcode.NOP))
        bubble.addInstructions(tail + 5, """
            move-object/from16 v0, v71
            move-object/from16 v1, v72
            move-object/from16 v3, v43
            invoke-static {v0, v1, v3, v8}, $MANUAL->compose($CHAT$MESSAGE$SCOPE$COMPOSER)V
            invoke-static {v8}, Landroidx/compose/runtime/ComposerKt;->sourceInformationMarkerEnd(Landroidx/compose/runtime/Composer;)V
        """)
        view.addReceiptBridges()
    }
}

private fun MutableClass.replaceGlobalReceiptRow() {
    val section = methods.singleOrNull { it.name == "SettingsScreen\$lambda\$15\$0\$2" }
        ?: throw PatchException("Main messaging settings section not found")
    val code = section.implementation ?: throw PatchException("Main settings have no code")
    val title = code.instructions.indices.singleOrNull { i ->
        ((code.instructions[i] as? ReferenceInstruction)?.reference as? StringReference)?.string == "Send Read Receipts"
    } ?: throw PatchException("Main receipt switch not found")
    val at = title + 5
    val call = code.instructions[at] as? RegisterRangeInstruction
    val ref = (call as? ReferenceInstruction)?.reference as? MethodReference
    checked(code.registerCount == 17 && call?.startRegister == 0 && ref?.name == "SettingSwitch" &&
        ref.definingClass == "Lcom/localob/messaging/app/settings/SettingRowsKt;", "global receipt row")
    // Keep the original anchor for optional neighboring settings patches.
    code.replaceInstruction(at, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 15, 0, 0, 0, 0,
        ImmutableMethodReference(MODES, "globalRow", listOf(COMPOSER), "V")))
}

private fun MutableClass.replaceChatReceiptRow() {
    val row = methods.singleOrNull { it.name == "ReadReceiptSwitch" && it.parameterTypes == listOf(CHAT, COMPOSER, "I") }
        ?: throw PatchException("Conversation receipt switch not found")
    checked(row.implementation?.registerCount == 38, "per-chat receipt row")
    // Keep the caller and its original register/fingerprint for the wallpaper patch.
    row.addInstructions(0, """
        invoke-static/range {p0 .. p1}, $MODES->chatRow($CHAT$COMPOSER)V
        return-void
    """)
}

private fun MutableClass.addBridge(name: String, args: List<String>, registerCount: Int, code: String) {
    checked(methods.none { it.name == name }, "duplicate $name bridge")
    val method = MutableMethod(ImmutableMethod(type, name,
        args.map { ImmutableMethodParameter(it, emptySet(), null) }, "V",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, emptySet(), emptySet(),
        MutableMethodImplementation(registerCount)))
    method.addInstructions(0, code)
    methods.add(method)
}

private fun MutableClass.addReceiptBridges() {
    addBridge("stagReceiptButton", listOf(FN0, FN3, COMPOSER), 16, """
        move-object/from16 v0, p0
        const/4 v1, 0
        const/4 v2, 0
        const/4 v3, 0
        const/4 v4, 0
        const/4 v5, 0
        const/4 v6, 0
        const/4 v7, 0
        const/4 v8, 0
        move-object/from16 v9, p1
        move-object/from16 v10, p2
        const/4 v11, 0
        const/16 v12, 510
        invoke-static/range {v0 .. v12}, Landroidx/compose/material3/ButtonKt;->TextButton(${FN0}Landroidx/compose/ui/Modifier;ZLandroidx/compose/ui/graphics/Shape;Landroidx/compose/material3/ButtonColors;Landroidx/compose/material3/ButtonElevation;Landroidx/compose/foundation/BorderStroke;Landroidx/compose/foundation/layout/PaddingValues;Landroidx/compose/foundation/interaction/MutableInteractionSource;$FN3${COMPOSER}II)V
        return-void
    """)
    addBridge("stagReceiptLabel", listOf("Ljava/lang/String;", COMPOSER), 28, """
        move-object/from16 v0, p0
        const/4 v1, 0
        const-wide/16 v2, 0
        const/4 v4, 0
        const-wide/16 v5, 0
        const/4 v7, 0
        const/4 v8, 0
        const/4 v9, 0
        const-wide/16 v10, 0
        const/4 v12, 0
        const/4 v13, 0
        const-wide/16 v14, 0
        const/16 v16, 0
        const/16 v17, 0
        const/16 v18, 0
        const/16 v19, 0
        const/16 v20, 0
        const/16 v21, 0
        move-object/from16 v22, p1
        const/16 v23, 6
        const/16 v24, 0
        const v25, 262142
        invoke-static/range {v0 .. v25}, Landroidx/compose/material3/TextKt;->Text-Nvy7gAk(Ljava/lang/String;Landroidx/compose/ui/Modifier;JLandroidx/compose/foundation/text/TextAutoSize;JLandroidx/compose/ui/text/font/FontStyle;Landroidx/compose/ui/text/font/FontWeight;Landroidx/compose/ui/text/font/FontFamily;JLandroidx/compose/ui/text/style/TextDecoration;Landroidx/compose/ui/text/style/TextAlign;JIZIILkotlin/jvm/functions/Function1;Landroidx/compose/ui/text/TextStyle;${COMPOSER}III)V
        return-void
    """)
}
