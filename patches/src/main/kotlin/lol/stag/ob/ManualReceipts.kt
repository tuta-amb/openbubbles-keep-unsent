package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val MARK_READ = "Lcom/localob/messaging/backend/db/Chat\$markRead\$2;"
private const val RECEIPT_SENDER = "Lcom/localob/messaging/backend/rustpush/ReceiptSender;"
private const val CHAT_LIST = "Lcom/localob/messaging/app/messaging/ChatListScreenKt;"
private const val CHAT = "Lcom/localob/messaging/backend/domain/Chat;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val SHAPE = "Landroidx/compose/ui/graphics/Shape;"
private const val FN0 = "Lkotlin/jvm/functions/Function0;"
private const val FN2 = "Lkotlin/jvm/functions/Function2;"
private const val SCOPE = "Lkotlinx/coroutines/CoroutineScope;"
private const val MANUAL = "Llol/stag/ob/runtime/ManualReceipt;"

@Suppress("unused")
val manualReceipts = bytecodePatch(
    name = "Send read receipts only on request",
    description = "Suppresses automatic outgoing read receipts. Long-press an eligible chat for Send read receipt.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-receipt.mpe")
    execute {
        val mark = mutableClassDefBy(MARK_READ).methods.singleOrNull { it.name == "invokeSuspend" }?.implementation
            ?: throw PatchException("Local mark-read operation not found")
        val send = mark.oneCall(RECEIPT_SENDER, "sendReadReceipt")
        val call = mark.instructions[send] as? Instruction35c ?: throw PatchException("Receipt call layout changed")
        checked(call.opcode == Opcode.INVOKE_VIRTUAL && call.registerCount == 5 && call.registerF == 1,
            "automatic receipt notifyOthers argument")
        // Keep the native local/unread and own-device behavior; do not notify other participants.
        mark.addInstruction(send, BuilderInstruction11n(Opcode.CONST_4, call.registerF, 0))

        val chatList = mutableClassDefBy(CHAT_LIST)
        val menu = chatList.methods.singleOrNull { it.name == "ChatContextMenu--jUOA0U" }
            ?: throw PatchException("Chat menu not found")
        val code = menu.implementation ?: throw PatchException("Chat menu missing body")
        val build = code.oneCall("Lkotlin/collections/CollectionsKt;", "build")
        val list = code.instructions[build] as? Instruction35c
            ?: throw PatchException("Unexpected chat menu item list")
        checked(code.registerCount == 36 && list.registerC == 6 && menu.parameterTypes.first() == CHAT,
            "menu list, scope, and chat register layout")
        menu.addInstructions(build, "invoke-static {v6, v3, v5, v1}, $MANUAL->addMenuItem(Ljava/util/List;$FN0$SCOPE$CHAT)V")
        chatList.addReceiptBridges()
    }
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
    addBridge("stagReceiptRow", listOf(FN0, FN2, SHAPE, COMPOSER, "I"), 21, """
        move-object/from16 v0, p0
        move-object/from16 v1, p1
        move-object/from16 v2, p2
        const/4 v3, 0
        const/4 v4, 0
        const/4 v5, 0
        const/4 v6, 0
        const/4 v7, 0
        const/4 v8, 0
        const/4 v9, 0
        const/4 v10, 0
        const/4 v11, 0
        move-object/from16 v12, p3
        const/4 v13, 0
        const/4 v14, 0
        const/16 v15, 4088
        invoke-static/range {v0 .. v15}, Landroidx/compose/material3/MenuKt;->DropdownMenuItem($FN0$FN2${SHAPE}Landroidx/compose/ui/Modifier;$FN2$FN2${FN2}ZLandroidx/compose/material3/MenuItemColors;Landroidx/compose/foundation/layout/Arrangement${'$'}Horizontal;Landroidx/compose/foundation/layout/PaddingValues;Landroidx/compose/foundation/interaction/MutableInteractionSource;${COMPOSER}III)V
        return-void
    """)
    addBridge("stagReceiptLabel", listOf(COMPOSER, "I"), 28, """
        const-string v0, "Send read receipt"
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
        move-object/from16 v22, p0
        const/16 v23, 6
        const/16 v24, 0
        const v25, 262142
        invoke-static/range {v0 .. v25}, Landroidx/compose/material3/TextKt;->Text-Nvy7gAk(Ljava/lang/String;Landroidx/compose/ui/Modifier;JLandroidx/compose/foundation/text/TextAutoSize;JLandroidx/compose/ui/text/font/FontStyle;Landroidx/compose/ui/text/font/FontWeight;Landroidx/compose/ui/text/font/FontFamily;JLandroidx/compose/ui/text/style/TextDecoration;Landroidx/compose/ui/text/style/TextAlign;JIZIILkotlin/jvm/functions/Function1;Landroidx/compose/ui/text/TextStyle;${COMPOSER}III)V
        return-void
    """)
}
