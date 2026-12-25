package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val GATE = "Llol/stag/ob/runtime/AutoDownload;"
private const val SCREENS = "Lcom/localob/messaging/app/messaging/"
private const val PREFS = "Lcom/localob/messaging/backend/prefs/SetupPrefs;"
private const val ATTACHMENT = "Lcom/localob/messaging/backend/domain/Attachment;"

@Suppress("unused")
val wifiAutoDownload = bytecodePatch(
    name = "Limit automatic attachment downloads",
    description = "Adds a Wi-Fi only option for automatic downloads, and pauses them while Data Saver is on.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    extendWith("manual-autodownload.mpe")
    execute {
        mutableClassDefBy(SETTINGS_SCREEN).addGlobalSetting("wifiDownloadRow")

        // Background effects read the stock setting directly.
        gateSetting("${SCREENS}AudioAttachmentBubbleKt\$AudioAttachmentBubble\$1\$1;", "invokeSuspend")
        gateSetting("${SCREENS}ConversationViewScreenKt\$AttachmentBubble\$3\$1;", "invokeSuspend")
        gateSetting("${SCREENS}ConversationViewScreenKt\$MediaStack\$1\$1;", "invokeSuspend")
        gateSetting("Lcom/localob/messaging/app/notifications/ChatNotifications;", "picturePath\$local_ob_ui")

        // These screens collect the setting as UI state. Filtering the read also shows their download button.
        gateState("${SCREENS}ChatContentSectionsKt;", "MediaThumbnail\$lambda\$2")
        gateState("${SCREENS}ChatContentSectionsKt;", "FullScreenMedia\$lambda\$2")
        gateState("${SCREENS}AppleLocationKt;", "LocationBubble\$lambda\$2")

        // Voice messages and photo stacks have no download tap of their own.
        val play = method("${SCREENS}AudioAttachmentBubbleKt;", "AudioAttachmentBubble\$lambda\$21\$0")
        checked(play.parameterTypes.getOrNull(4) == ATTACHMENT, "voice message play tap")
        play.addInstructions(0, "invoke-static/range {p4 .. p4}, $GATE->fetch($ATTACHMENT)Z")

        val open = method("${SCREENS}ConversationViewScreenKt;",
            "MediaStack\$lambda\$14\$10\$0\$0\$1\$8\$0")
        checked(open.parameterTypes.firstOrNull() == ATTACHMENT && open.implementation?.registerCount == 10,
            "photo stack tap")
        open.addInstructionsWithLabels(0, """
            invoke-static/range {p0 .. p0}, $GATE->fetch($ATTACHMENT)Z
            move-result v0
            if-eqz v0, :stock
            sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
            return-object v0
            :stock
            nop
        """)
    }
}

private fun BytecodePatchContext.method(owner: String, name: String): MutableMethod =
    mutableClassDefBy(owner).methods.singleOrNull { it.name == name }
        ?: throw PatchException("$owner->$name not found")

private fun BytecodePatchContext.gateSetting(owner: String, name: String) {
    val target = method(owner, name)
    val code = target.implementation ?: throw PatchException("$name has no body")
    val call = code.oneCall(PREFS, "getAutoDownloadAttachments")
    val result = code.instructions.getOrNull(call + 1) as? OneRegisterInstruction
    checked(result?.opcode == Opcode.MOVE_RESULT && result.registerA < 16, "$name download setting")
    val register = "v${result!!.registerA}"
    target.addInstructions(call + 2, """
        invoke-static {$register}, $GATE->allowed(Z)Z
        move-result $register
    """)
}

private fun BytecodePatchContext.gateState(owner: String, name: String) {
    val target = method(owner, name)
    val code = target.implementation ?: throw PatchException("$name has no body")
    val last = code.instructions.size - 1
    val end = code.instructions[last] as? OneRegisterInstruction
    checked(target.returnType == "Z" && end?.opcode == Opcode.RETURN && end.registerA < 16 &&
        code.instructions.count { it.opcode == Opcode.RETURN } == 1, "$name return")
    val register = "v${end!!.registerA}"
    target.addInstructions(last, """
        invoke-static {$register}, $GATE->allowed(Z)Z
        move-result $register
    """)
}
