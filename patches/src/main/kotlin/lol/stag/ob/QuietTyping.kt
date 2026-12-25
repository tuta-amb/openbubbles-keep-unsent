package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch

@Suppress("unused")
val quietTyping = bytecodePatch(
    name = "Do not send typing indicators",
    description = "Stops this app from publishing typing indicators. Incoming indicators are unchanged.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        val chat = mutableClassDefBy("Lcom/localob/messaging/backend/db/Chat;")
        val method = chat.methods.singleOrNull {
            it.name == "setTyping" && it.parameterTypes == listOf("Z", "Lkotlin/coroutines/Continuation;") &&
                it.returnType == "Ljava/lang/Object;"
        } ?: throw PatchException("Outgoing typing entry point not found")
        val code = method.implementation ?: throw PatchException("Outgoing typing has no code")
        code.oneCall("Lkotlinx/coroutines/BuildersKt;", "withContext")
        checked(code.registerCount == 6, "typing coroutine entry")
        method.addInstructions(0, """
            sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
            return-object v0
        """)
    }
}
