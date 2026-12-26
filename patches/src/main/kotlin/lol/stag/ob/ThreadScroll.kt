package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val DB_CHAT = "Lcom/localob/messaging/backend/db/Chat;"

/*
 * A reply thread pages oldest first. Stock jumps to the last loaded message on open, then animates
 * on to each further page. A first page of 250 holds most whole threads, leaving nothing to chase.
 */
@Suppress("unused")
val threadScroll = bytecodePatch(
    name = "Open reply threads at the latest message",
    description = "Loads up to 250 thread replies at once so they no longer scroll down after opening.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        val thread = mutableClassDefBy(DB_CHAT).methods.singleOrNull { it.name == "threadMessages" }
            ?: throw PatchException("Thread message paging not found")
        val code = thread.implementation ?: throw PatchException("Thread message paging has no code")
        val at = code.oneCall("Landroidx/paging/PagingConfig;", "<init>") - 2
        val initial = code.instructions[at]
        checked((initial as? NarrowLiteralInstruction)?.narrowLiteral == 40 &&
            (initial as? OneRegisterInstruction)?.registerA == 5, "thread first page size")
        thread.replaceInstruction(at, "const/16 v5, 0xfa")
    }
}
