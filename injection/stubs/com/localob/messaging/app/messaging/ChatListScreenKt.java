package com.localob.messaging.app.messaging;

import androidx.compose.runtime.Composer;
import androidx.compose.ui.graphics.Shape;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function2;

/** Signatures of bridges the patch creates. Not packaged. */
public final class ChatListScreenKt {
    public static native void stagReceiptLabel(Composer composer, int changed);
    public static native void stagReceiptRow(Function0<?> onClick, Function2<?, ?, ?> label,
                                             Shape shape, Composer composer, int changed);
}
