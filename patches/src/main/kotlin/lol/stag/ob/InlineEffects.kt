package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val STATE = "Lcom/localob/messaging/app/messaging/composer/MessageComposerState;"
private const val BAR = "Lcom/localob/messaging/app/messaging/composer/MessageComposerBarKt;"
private const val EFFECTS = "Llol/stag/ob/runtime/InlineEffects;"
private const val BUFFER = "Landroidx/compose/foundation/text/input/TextFieldBuffer;"
private const val DRAFT = "Lcom/localob/messaging/backend/domain/ComposerDraft;"
private const val BUILDER = "Lkotlin/jvm/functions/Function1;"

@Suppress("unused")
val inlineEffects = bytecodePatch(
    name = "Add inline text effects",
    description = "Select text in the composer and choose Text Effects to animate just that part.",
    default = false,
) {
    compatibleWith(openBubbles)
    extendWith("manual-inline.mpe")
    execute {
        val bar = mutableClassDefBy(BAR)
        val field = bar.named("StyledMessageTextField-GHTll3U")
        val code = field.implementation ?: throw PatchException("Composer text field has no body")
        val menu = code.oneCall(
            "Landroidx/compose/foundation/text/contextmenu/modifier/TextContextMenuModifierKt;",
            "appendTextContextMenuComponents",
        )
        checked(code.registerCount == 75 && menu == 304, "composer selection menu")
        // v1 is the composer state, v5 the stock menu builder and v12 the Composer.
        field.addInstructions(menu, """
            invoke-static {v1, v5, v12}, $EFFECTS->menu($STATE${BUILDER}Landroidx/compose/runtime/Composer;)$BUILDER
            move-result-object v5
        """)

        bar.wrap("StyledMessageTextField_GHTll3U\$lambda\$7\$0", 3, """
            invoke-static {p0, p1}, $BAR->stockInline($STATE$BUFFER)V
            invoke-static {p0, p1}, $EFFECTS->decorate($STATE$BUFFER)V
            return-void
        """)

        val state = mutableClassDefBy(STATE)
        state.wrap("toContentRuns", 2, """
            invoke-virtual {p0}, $STATE->stockInline()Ljava/util/List;
            move-result-object v0
            invoke-static {p0, v0}, $EFFECTS->runs(${STATE}Ljava/util/List;)Ljava/util/List;
            move-result-object v0
            return-object v0
        """)
        state.wrap("annotationsJson", 2, """
            invoke-static {p0}, $EFFECTS->annotating($STATE)V
            invoke-direct {p0}, $STATE->stockInline()Ljava/lang/String;
            move-result-object v0
            invoke-static {v0}, $EFFECTS->annotate(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v0
            return-object v0
        """)
        state.named("onUserInput-h5sm0ck\$local_ob_ui").addInstructions(0,
            "invoke-static/range {p0 .. p4}, $EFFECTS->edited(${STATE}Ljava/lang/CharSequence;Ljava/lang/CharSequence;J)V")
        state.named("clear").addInstructions(0, "invoke-static/range {p0 .. p0}, $EFFECTS->cleared($STATE)V")
        state.named("restore").addInstructions(0, "invoke-static/range {p0 .. p1}, $EFFECTS->restored($STATE$DRAFT)V")
        state.named("loadForEdit").addInstructions(0,
            "invoke-static/range {p0 .. p1}, $EFFECTS->editing(${STATE}Ljava/util/List;)V")

        // The selection getter has a mangled name that Java cannot call.
        val selection = MutableMethod(ImmutableMethod(STATE, "stagInlineSelection", emptyList(), "J",
            AccessFlags.PUBLIC.value, emptySet(), emptySet(), MutableMethodImplementation(3)))
        selection.addInstructions(0, """
            invoke-virtual {p0}, $STATE->getSelection-d9O1mEE()J
            move-result-wide v0
            return-wide v0
        """)
        state.methods.add(selection)
    }
}

private fun MutableClass.named(name: String): MutableMethod = methods.singleOrNull { it.name == name }
    ?: throw PatchException("$type->$name not found")

/** Renames the stock method to stockInline and puts a wrapper with the same signature in its place. */
private fun MutableClass.wrap(name: String, registers: Int, body: String) {
    val stock = named(name)
    checked(methods.none { it.name == "stockInline" && it.parameterTypes.map(CharSequence::toString) ==
        stock.parameterTypes.map(CharSequence::toString) && it.returnType == stock.returnType }, "duplicate $name wrapper")
    fun copy(newName: String, code: MutableMethodImplementation) = MutableMethod(ImmutableMethod(type, newName,
        stock.parameterTypes.map { ImmutableMethodParameter(it.toString(), emptySet(), null) }, stock.returnType,
        stock.accessFlags, emptySet(), emptySet(), code))
    val original = copy("stockInline", stock.implementation as? MutableMethodImplementation
        ?: throw PatchException("$name has no body"))
    val parameters = stock.parameterTypes.size + if (AccessFlags.STATIC.isSet(stock.accessFlags)) 0 else 1
    val wrapper = copy(name, MutableMethodImplementation(maxOf(registers, parameters + 1)))
    wrapper.addInstructions(0, body)
    methods.remove(stock)
    methods.add(original)
    methods.add(wrapper)
}
