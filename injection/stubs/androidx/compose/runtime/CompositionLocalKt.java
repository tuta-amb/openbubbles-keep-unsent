package androidx.compose.runtime;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function2;
public final class CompositionLocalKt {
    public static native <T> ProvidableCompositionLocal<T> staticCompositionLocalOf(Function0<T> fallback);
    public static native void CompositionLocalProvider(ProvidedValue<?>[] values,
        Function2<Composer, Integer, Unit> content, Composer composer, int flags);
}
