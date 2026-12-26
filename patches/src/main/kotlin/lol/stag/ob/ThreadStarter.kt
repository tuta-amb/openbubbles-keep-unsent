package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode

private const val MERGED = "Lcom/localob/messaging/backend/domain/MergedChat;"
private const val CHAT = "Lcom/localob/messaging/backend/domain/Chat;"
private const val LOOKUP = "Lcom/localob/messaging/backend/domain/MergedChat\$threadMessages\$1;"

/**
 * A merged conversation picks the chat that holds a thread's first message, and returns nothing
 * when no chat has it, which leaves the reply overlay invisible. Fall back to the first chat so the
 * replies that are stored still show.
 */
internal val threadStarterFallback = bytecodePatch {
    compatibleWith(openBubbles)
    execute {
        val method = mutableClassDefBy(LOOKUP).methods.singleOrNull { it.name == "invokeSuspend" }
            ?: throw PatchException("Merged thread lookup not found")
        val code = method.implementation ?: throw PatchException("Merged thread lookup has no code")
        val empty = code.oneCall("Landroidx/paging/PagingData\$Companion;", "empty")
        // if-nez v2, sget-object Companion, invoke empty()
        val branch = empty - 2
        checked(code.registerCount == 13 && code.instructions[branch].opcode == Opcode.IF_NEZ, "merged thread lookup")
        method.addInstructionsWithLabels(
            branch,
            """
                if-nez v2, :found
                iget-object v12, v11, $LOOKUP->this${'$'}0:$MERGED
                invoke-static {v12}, $MERGED->access${'$'}getChats($MERGED)Ljava/util/List;
                move-result-object v12
                invoke-static {v12}, Lkotlin/collections/CollectionsKt;->firstOrNull(Ljava/util/List;)Ljava/lang/Object;
                move-result-object v2
                check-cast v2, $CHAT
            """,
            ExternalLabel("found", method.getInstruction(branch)),
        )
    }
}
