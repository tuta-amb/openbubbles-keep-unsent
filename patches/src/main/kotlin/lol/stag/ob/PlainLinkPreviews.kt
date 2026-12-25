package lol.stag.ob

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch

private const val VIEW = "Lcom/localob/messaging/app/messaging/ConversationViewScreenKt;"
private const val LINK = "Lcom/localob/messaging/backend/domain/BalloonContent\$LinkPreview;"
private const val TEXT_RUN = "Lcom/localob/messaging/backend/domain/ContentRun\$Text;"
private const val GESTURES = "Lcom/localob/messaging/app/messaging/MessagePartGestures;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val ANNOTATED = "Landroidx/compose/ui/text/AnnotatedString;"

@Suppress("unused")
val plainLinkPreviews = bytecodePatch(
    name = "Show links without preview cards",
    description = "Adds a global setting for rich cards or plain tappable URLs. Not a network block.",
    default = false,
) {
    compatibleWith(openBubbles)
    dependsOn(displaySettings)
    execute {
        val methods = mutableClassDefBy(VIEW).methods
        val preview = methods.singleOrNull {
            it.name == "LinkPreviewCard" && it.returnType == "V" &&
                it.parameterTypes == listOf(LINK, "Ljava/lang/String;", "Z", GESTURES, "Z", COMPOSER, "I", "I")
        } ?: throw PatchException("Link card composable not found")
        val code = preview.implementation ?: throw PatchException("Link card missing implementation")
        checked(code.registerCount == 43 && listOf("renderTextRuns", "TextBubble").all { name ->
            methods.count { it.name == name } == 1
        }, "plain text rendering methods")
        // Use stock URL annotation and bubble handling. Leave the source message, its metadata and
        // background network policy alone. Retain the caller's tap/long-press and overlay behavior.
        preview.addInstructions(0, """
            invoke-static {}, $DISPLAY_SETTINGS->showLinkPreviews()Z
            move-result v0
            if-nez v0, :stock_card
            move-object/from16 v0, p0
            invoke-virtual {v0}, $LINK->getOriginalUrl()Ljava/lang/String;
            move-result-object v1
            if-eqz v1, :canonical
            invoke-virtual {v1}, Ljava/lang/String;->isEmpty()Z
            move-result v2
            if-eqz v2, :have_url
          :canonical
            invoke-virtual {v0}, $LINK->getUrl()Ljava/lang/String;
            move-result-object v1
          :have_url
            move-object/from16 v2, p1
            if-eqz v2, :just_url
            invoke-virtual {v2}, Ljava/lang/String;->isEmpty()Z
            move-result v3
            if-nez v3, :just_url
            if-eqz v1, :render
            invoke-virtual {v2, v1}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z
            move-result v3
            if-nez v3, :render
            new-instance v3, Ljava/lang/StringBuilder;
            invoke-direct {v3}, Ljava/lang/StringBuilder;-><init>()V
            invoke-virtual {v3, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
            const/16 v4, 0xa
            invoke-virtual {v3, v4}, Ljava/lang/StringBuilder;->append(C)Ljava/lang/StringBuilder;
            invoke-virtual {v3, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
            invoke-virtual {v3}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
            move-result-object v2
            goto :render
          :just_url
            move-object v2, v1
            if-nez v2, :render
            return-void
          :render
            new-instance v0, $TEXT_RUN
            const/4 v3, 0
            const/4 v4, 2
            invoke-direct {v0, v2, v3, v4, v3}, $TEXT_RUN-><init>(Ljava/lang/String;Lcom/localob/messaging/backend/domain/RunFormat;ILkotlin/jvm/internal/DefaultConstructorMarker;)V
            invoke-static {v0}, Ljava/util/Collections;->singletonList(Ljava/lang/Object;)Ljava/util/List;
            move-result-object v0
            move/from16 v1, p2
            invoke-static {v0, v1}, $VIEW->renderTextRuns(Ljava/util/List;Z)$ANNOTATED
            move-result-object v0
            move-object/from16 v2, p3
            const/4 v3, 0
            const/4 v4, 0
            move/from16 v5, p4
            and-int/lit8 v11, p7, 0x10
            if-eqz v11, :follow_ready
            const/4 v5, 1
          :follow_ready
            const/4 v6, 0
            const/4 v7, 0
            move-object/from16 v8, p5
            const/4 v9, 0
            const/16 v10, 0xd8
            and-int/lit8 v11, p7, 0x08
            if-eqz v11, :text_bubble
            const/16 v10, 0xdc
          :text_bubble
            invoke-static/range {v0 .. v10}, $VIEW->TextBubble(${ANNOTATED}Z${GESTURES}ZLjava/lang/String;ZFLjava/util/Map;${COMPOSER}II)V
            return-void
          :stock_card
            nop
        """)
        mutableClassDefBy(SETTINGS_SCREEN).addGlobalSetting("linkPreviewRow")
    }
}
