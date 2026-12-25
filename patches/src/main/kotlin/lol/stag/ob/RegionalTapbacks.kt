package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val PICKER = "Lcom/localob/messaging/app/messaging/EmojiPickerKt;"
private const val STICKERS = "Lcom/localob/messaging/app/messaging/composer/EmojiStickersKt;"
private const val SEARCH = "Llol/stag/ob/runtime/EmojiSearch;"
private const val GRID = "Landroidx/compose/foundation/lazy/grid/LazyGridState;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val FN1 = "Lkotlin/jvm/functions/Function1;"
private const val FN2 = "Lkotlin/jvm/functions/Function2;"
private const val REGION = "Llol/stag/ob/runtime/RegionalTapbacks;"

@Suppress("unused")
val regionalIndicators = bytecodePatch(
    name = "Add emoji search and regional Tapbacks",
    description = "Search emoji by name or keyword in both pickers. Also adds single regional indicator letters A–Z to the Tapback Flags category.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-regionaltapbacks.mpe")
    execute {
        val view = mutableClassDefBy(PICKER)
        val methods = view.methods
        val reactions = methods.singleOrNull { it.name == "ReactionPicker" && it.returnType == "V" }
            ?: throw PatchException("Reaction picker not found")
        val stickers = mutableClassDefBy(STICKERS).methods.singleOrNull { it.name == "EmojiStickers" && it.returnType == "V" }
            ?: throw PatchException("Sticker emoji picker not found")
        reactions.search(PICKER, "ReactionPicker\$lambda\$1", 25, "tapbacks", 0, "v20")
        stickers.search(STICKERS, "EmojiStickers\$lambda\$1", 16, "stickers", 1, "v13")

        val grid = methods.singleOrNull { it.name == "PickerGrid" && it.returnType == "V" }
            ?: throw PatchException("Shared picker grid not found")
        val layout = grid.implementation ?: throw PatchException("Shared picker grid has no code")
        val column = layout.oneCall("Landroidx/compose/foundation/layout/ColumnKt;", "columnMeasurePolicy")
        val box = layout.oneCall("Landroidx/compose/foundation/layout/BoxKt;", "maybeCachedBoxMeasurePolicy")
        checked(layout.registerCount == 33 && column == 93 && box == 172 &&
            grid.parameterTypes.take(2) == listOf("Ljava/util/List;", GRID), "search field in picker column")
        grid.addInstructions(157, "invoke-static {v1, v2, v14}, $SEARCH->row(Ljava/util/List;$GRID$COMPOSER)V")
        view.installSearchBridges()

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

private fun MutableMethod.search(owner: String, read: String, registers: Int, filter: String,
                                 first: Int, grid: String) {
    val code = implementation ?: throw PatchException("Picker is missing a body")
    val from = code.oneCall(owner, read)
    val call = code.oneCall(PICKER, "PickerGrid")
    val result = code.instructions.getOrNull(from + 1) as? OneRegisterInstruction
    val range = code.instructions[call] as? RegisterRangeInstruction
    checked(code.registerCount == registers && result?.opcode == Opcode.MOVE_RESULT_OBJECT && result.registerA == 0 &&
        range?.startRegister == first && range.registerCount == 6, "search filter and grid arguments")
    // Apply the query before the stock remember() key reads the catalog. This keeps both pickers'
    // own taps, sticker drags and variant controls, and doesn't touch their shared base catalog.
    // Hand the grid over with a range invoke so no register has to be borrowed. These large Compose
    // methods keep values live in registers that look free, and ART rejects the class if one changes type.
    val bind = "invoke-static/range {$grid .. $grid}, $SEARCH->bind($GRID)V"
    addInstructions(call, """
        $bind
        invoke-static {v$first}, $SEARCH->sections(Ljava/util/List;)Ljava/util/List;
        move-result-object v$first
    """)
    addInstructions(from + 2, """
        $bind
        invoke-static {v0}, $SEARCH->$filter(Ljava/util/Map;)Ljava/util/Map;
        move-result-object v0
    """)
}

private fun MutableClass.addSearchBridge(name: String, args: List<String>, registers: Int, body: String) {
    checked(methods.none { it.name == name }, "duplicate $name bridge")
    val method = MutableMethod(ImmutableMethod(type, name,
        args.map { ImmutableMethodParameter(it, emptySet(), null) }, "V",
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, emptySet(), emptySet(),
        MutableMethodImplementation(registers)))
    method.addInstructions(0, body)
    methods.add(method)
}

private fun MutableClass.installSearchBridges() {
    addSearchBridge("stagEmojiSearchField", listOf("Ljava/lang/String;", FN1, FN2, COMPOSER), 32, """
        move-object/from16 v0, p0
        move-object/from16 v1, p1
        sget-object v2, Landroidx/compose/ui/Modifier;->Companion:Landroidx/compose/ui/Modifier${'$'}Companion;
        check-cast v2, Landroidx/compose/ui/Modifier;
        const/4 v3, 0
        const/4 v4, 1
        const/4 v5, 0
        invoke-static {v2, v3, v4, v5}, Landroidx/compose/foundation/layout/SizeKt;->fillMaxWidth${'$'}default(Landroidx/compose/ui/Modifier;FILjava/lang/Object;)Landroidx/compose/ui/Modifier;
        move-result-object v2
        const/4 v3, 0
        const/4 v4, 0
        const/4 v5, 0
        move-object/from16 v6, p2
        const/4 v7, 0
        const/4 v8, 0
        const/4 v9, 0
        const/4 v10, 0
        const/4 v11, 0
        const/4 v12, 0
        const/4 v13, 0
        const/4 v14, 0
        const/4 v15, 0
        const/16 v16, 0
        const/16 v17, 1
        const/16 v18, 0
        const/16 v19, 0
        const/16 v20, 0
        const/16 v21, 0
        const/16 v22, 0
        move-object/from16 v23, p3
        const/16 v24, 0
        const/16 v25, 0
        const/16 v26, 0
        const v27, 0x7dffb8
        invoke-static/range {v0 .. v27}, Landroidx/compose/material3/OutlinedTextFieldKt;->OutlinedTextField(Ljava/lang/String;${FN1}Landroidx/compose/ui/Modifier;ZZLandroidx/compose/ui/text/TextStyle;${FN2}${FN2}${FN2}${FN2}${FN2}${FN2}${FN2}ZLandroidx/compose/ui/text/input/VisualTransformation;Landroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;ZIILandroidx/compose/foundation/interaction/MutableInteractionSource;Landroidx/compose/ui/graphics/Shape;Landroidx/compose/material3/TextFieldColors;${COMPOSER}IIII)V
        return-void
    """)
    addSearchBridge("stagEmojiSearchLabel", listOf("Ljava/lang/String;", COMPOSER), 28, """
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
        const/16 v23, 0
        const/16 v24, 0
        const v25, 524286
        invoke-static/range {v0 .. v25}, Landroidx/compose/material3/TextKt;->Text-Nvy7gAk(Ljava/lang/String;Landroidx/compose/ui/Modifier;JLandroidx/compose/foundation/text/TextAutoSize;JLandroidx/compose/ui/text/font/FontStyle;Landroidx/compose/ui/text/font/FontWeight;Landroidx/compose/ui/text/font/FontFamily;JLandroidx/compose/ui/text/style/TextDecoration;Landroidx/compose/ui/text/style/TextAlign;JIZIILkotlin/jvm/functions/Function1;Landroidx/compose/ui/text/TextStyle;${COMPOSER}III)V
        return-void
    """)
}
