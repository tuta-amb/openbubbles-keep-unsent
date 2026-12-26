package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val RECEIPT_SENDER = "Lcom/localob/messaging/backend/rustpush/ReceiptSender;"
private const val CONVERSATION = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val DB_CHAT = "Lcom/localob/messaging/backend/db/Chat;"
private const val CHAT = "Lcom/localob/messaging/backend/domain/Chat;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val FN0 = "Lkotlin/jvm/functions/Function0;"
private const val TARGET = "Lcom/localob/messaging/app/messaging/ReactionTarget;"
private const val MENU_ITEM = "Lcom/localob/messaging/app/messaging/MessageActionItem;"
private const val MODES = "Llol/stag/ob/runtime/ReceiptModes;"
private const val EVENT = "Lcom/localob/messaging/backend/rust/MessageInst;"
private const val MANUAL = "Llol/stag/ob/runtime/ManualReceipt;"

@Suppress("unused")
val manualReceipts = bytecodePatch(
    name = "Send read receipts only on request",
    description = "Set a default or per-chat receipt mode, and send receipts manually from the long-press menu of eligible received iMessages.",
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
            invoke-static {v11, v10}, $MANUAL->certification(${EVENT}Lcom/localob/messaging/backend/rust/CertifiedContext;)Lcom/localob/messaging/backend/rust/CertifiedContext;
            move-result-object v10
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

        val overlay = mutableClassDefBy(CONVERSATION).methods.singleOrNull { it.name == "ReactionOverlay" }
            ?: throw PatchException("Long-press menu not found")
        val menu = overlay.implementation ?: throw PatchException("Long-press menu has no body")
        val items = menu.instructions.indices.singleOrNull { i ->
            val ref = (menu.instructions[i] as? ReferenceInstruction)?.reference as? MethodReference
            ref?.name == "listOfNotNull" && ref.parameterTypes.map(CharSequence::toString) == listOf("[Ljava/lang/Object;")
        } ?: throw PatchException("Long-press actions not found")
        val result = menu.instructions[items + 1] as? OneRegisterInstruction
        val composer = (menu.instructions[items + 3] as? Instruction35c)?.registerC
        checked(menu.registerCount == 63 && overlay.parameterTypes.size == 10 && overlay.parameterTypes[6] == CHAT &&
            result?.opcode == Opcode.MOVE_RESULT_OBJECT && result.registerA < 16 && composer != null,
            "long-press action list")
        // The stock menu item is package-private; the injected menu entries construct it from outside.
        mutableClassDefBy(MENU_ITEM).let { it.setAccessFlags(it.accessFlags or AccessFlags.PUBLIC.value) }
        overlay.addInstructions(items + 2, """
            invoke-static {v${result!!.registerA}, v$composer}, $MANUAL->menu(Ljava/util/List;$COMPOSER)Ljava/util/List;
            move-result-object v${result.registerA}
        """)
        overlay.addInstructions(0, """
            invoke-static/range {p0 .. p1}, $MANUAL->bindMenu($TARGET$FN0)V
            invoke-static/range {p6 .. p6}, $MANUAL->bindMenuChat($CHAT)V
        """)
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
