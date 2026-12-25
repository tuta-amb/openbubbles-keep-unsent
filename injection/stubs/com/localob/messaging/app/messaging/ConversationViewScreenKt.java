package com.localob.messaging.app.messaging;
import androidx.compose.runtime.Composer;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function3;
public final class ConversationViewScreenKt {
    public static native void stagReceiptButton(Function0<Unit> click, Function3<Object, Composer, Integer, Unit> content, Composer composer);
    public static native void stagReceiptLabel(String text, Composer composer);
}
