package com.localob.messaging.app.messaging;
import androidx.compose.runtime.Composer;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function2;
public final class EmojiPickerKt {
    public static native void stagEmojiSearchField(String query, Function1<String, Unit> onChange,
        Function2<Composer, Integer, Unit> label, Composer composer);
    public static native void stagEmojiSearchLabel(String label, Composer composer);
}
