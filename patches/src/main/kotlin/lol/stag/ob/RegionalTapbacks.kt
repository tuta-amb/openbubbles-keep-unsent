package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c

private const val PICKER = "Lcom/localob/messaging/app/messaging/EmojiPickerKt;"
private const val CATEGORY = "Lcom/localob/messaging/app/messaging/EmojiCategory;"
private const val REGION = "Llol/stag/ob/runtime/RegionalTapbacks;"

@Suppress("unused")
val regionalIndicators = bytecodePatch(
    name = "Add regional indicator Tapbacks",
    description = "Adds single regional indicator letters A–Z to the reaction picker's Flags category, using the stock emoji send path.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-regionaltapbacks.mpe")
    execute {
        val methods = mutableClassDefBy(PICKER).methods
        val picker = methods.singleOrNull { it.name == "ReactionPicker" && it.returnType == "V" }
            ?: throw PatchException("Reaction picker not found")
        val code = picker.implementation ?: throw PatchException("Reaction picker has no code")
        val titleAt = code.oneCall(CATEGORY, "getTitle")
        val sectionAt = code.oneCall(PICKER, "emojiSection")
        val title = code.instructions[titleAt] as? Instruction35c
        val section = code.instructions[sectionAt] as? Instruction35c
        checked(code.registerCount == 25 && sectionAt - titleAt == 4 && title?.registerC == 4 &&
            section?.registerCount == 4 && section.registerE == 1, "reaction picker category and item list")
        picker.addInstructions(titleAt, """
            invoke-static {v1, v4}, $REGION->forSection(Ljava/util/List;$CATEGORY)Ljava/util/List;
            move-result-object v1
        """)

        val glyph = methods.singleOrNull { it.name == "EmojiGlyph" && it.returnType == "V" }
            ?: throw PatchException("Reaction emoji renderer not found")
        val glyphCode = glyph.implementation ?: throw PatchException("Reaction emoji renderer has no code")
        checked(glyphCode.registerCount == 45 && glyph.parameterTypes.firstOrNull() == "Ljava/lang/String;",
            "picker glyph text argument")
        glyph.addInstructions(0, """
            invoke-static/range {p0 .. p0}, $REGION->pickerGlyph(Ljava/lang/String;)Ljava/lang/String;
            move-result-object p0
        """)
    }
}
