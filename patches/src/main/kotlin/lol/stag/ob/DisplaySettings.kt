package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

internal const val DISPLAY_SETTINGS = "Llol/stag/ob/runtime/DisplaySettings;"
internal const val SETTINGS_COMPOSER = "Landroidx/compose/runtime/Composer;"
internal const val SETTINGS_CHAT = "Lcom/localob/messaging/backend/domain/Chat;"
internal const val SETTINGS_SCREEN = "Lcom/localob/messaging/app/settings/SettingsScreenKt;"
internal const val CHAT_SETTINGS_SCREEN = "Lcom/localob/messaging/app/messaging/ChatSettingsScreenKt;"
private const val APPLICATION = "Lcom/localob/messaging/app/LocalObApplication;"
private const val SETTING_ROWS = "Lcom/localob/messaging/app/settings/SettingRowsKt;"

internal val displaySettings = bytecodePatch {
    extendWith("manual-settings.mpe")
    execute {
        val start = mutableClassDefBy(APPLICATION).methods.singleOrNull {
            it.name == "onCreate" && it.parameterTypes.isEmpty() && it.returnType == "V"
        } ?: throw PatchException("Application initialization not found")
        val code = start.implementation ?: throw PatchException("Application initialization has no code")
        val superCall = code.oneCall("Landroid/app/Application;", "onCreate")
        checked(superCall == 0 && code.registerCount == 7, "private settings initialization")
        start.addInstructions(superCall + 1, "invoke-static {p0}, $DISPLAY_SETTINGS->init(Landroid/content/Context;)V")
        // Added before any dependent patch adds a row, so it stays below all of them.
        mutableClassDefBy(SETTINGS_SCREEN).addGlobalSetting("versionRow")
    }
}

internal fun MutableClass.addGlobalSetting(name: String) {
    val section = methods.singleOrNull { it.name == "SettingsScreen\$lambda\$15\$0\$2" }
        ?: throw PatchException("Main messaging settings section not found")
    val code = section.implementation ?: throw PatchException("Main messaging settings have no code")
    val label = code.instructions.indices.singleOrNull { index ->
        ((code.instructions[index] as? ReferenceInstruction)?.reference as? StringReference)?.string == "Send Read Receipts"
    } ?: throw PatchException("Main settings read receipt row not found")
    val call = code.instructions.getOrNull(label + 5)
    val target = (call as? ReferenceInstruction)?.reference as? MethodReference
    checked(section.parameterTypes.getOrNull(7) == SETTINGS_COMPOSER && code.registerCount == 17 &&
        ((target?.definingClass == SETTING_ROWS && target.name == "SettingSwitch" &&
            (call as? RegisterRangeInstruction)?.startRegister == 0) ||
         (target?.definingClass == "Llol/stag/ob/runtime/ReceiptModes;" && target.name == "globalRow" &&
            (call as? Instruction35c)?.registerC == 15)), "main settings row insertion")
    section.addInstructions(label + 6, "invoke-static {v15}, $DISPLAY_SETTINGS->$name($SETTINGS_COMPOSER)V")
}

internal fun MutableClass.addChatSetting(name: String) {
    val section = methods.singleOrNull { it.name == "ChatSettingsScreen\$lambda\$43\$0\$3" }
        ?: throw PatchException("Conversation settings section not found")
    val code = section.implementation ?: throw PatchException("Conversation settings have no code")
    val after = code.oneCall(CHAT_SETTINGS_SCREEN, "ReadReceiptSwitch")
    val call = code.instructions[after] as? Instruction35c
    checked(section.parameterTypes.firstOrNull() == SETTINGS_CHAT &&
        section.parameterTypes.getOrNull(3) == SETTINGS_COMPOSER && code.registerCount == 8 &&
        call?.registerC == 3 && call.registerD == 6, "conversation settings row insertion")
    section.addInstructions(after + 1, "invoke-static {v3, v6}, $DISPLAY_SETTINGS->$name($SETTINGS_CHAT$SETTINGS_COMPOSER)V")
}
