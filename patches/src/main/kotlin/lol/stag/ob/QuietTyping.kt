package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val CONTINUATION = "Lkotlin/coroutines/Continuation;"
private const val MERGED = "Lcom/localob/messaging/backend/domain/MergedChat;"

@Suppress("unused")
val quietTyping = bytecodePatch(
    name = "Do not send typing indicators",
    description = "Sending is off by default. Set a global default or override it per conversation. Incoming indicators are unchanged.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    execute {
        val direct = mutableClassDefBy("Lcom/localob/messaging/backend/db/Chat;").typingMethod()
        val stock = direct.implementation ?: throw PatchException("Outgoing typing has no code")
        stock.oneCall("Lkotlinx/coroutines/BuildersKt;", "withContext")
        checked(stock.registerCount == 6, "typing coroutine entry")
        direct.addSendGate()

        val merged = mutableClassDefBy(MERGED).typingMethod()
        val code = merged.implementation ?: throw PatchException("Merged typing has no code")
        val at = code.oneCall(SETTINGS_CHAT, "setTyping")
        val call = code.instructions[at] as? Instruction35c
        checked(code.registerCount == 4 && call?.opcode == Opcode.INVOKE_INTERFACE &&
            call.registerCount == 3 && call.registerC == 1 && call.registerD == 2 && call.registerE == 3,
            "merged typing dispatch")
        code.replaceInstruction(at, BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 1, 2, 3, 0, 0,
            ImmutableMethodReference(DISPLAY_SETTINGS, "mergedTyping", listOf(SETTINGS_CHAT, "Z", CONTINUATION), "Ljava/lang/Object;")))
        merged.addSendGate()
        mutableClassDefBy(SETTINGS_SCREEN).addGlobalSetting("typingDefaultRow")
        mutableClassDefBy(CHAT_SETTINGS_SCREEN).addChatSetting("typingChatRow")
    }
}

private fun MutableClass.typingMethod(): MutableMethod = methods.singleOrNull {
    it.name == "setTyping" && it.parameterTypes == listOf("Z", CONTINUATION) && it.returnType == "Ljava/lang/Object;"
} ?: throw PatchException("Outgoing typing entry point not found in $type")

private fun MutableMethod.addSendGate() {
    addInstructions(0, """
        invoke-static {p0, p1}, $DISPLAY_SETTINGS->allowTyping(${SETTINGS_CHAT}Z)Z
        move-result v0
        if-nez v0, :stock_typing
        sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v0
      :stock_typing
        nop
    """)
}
