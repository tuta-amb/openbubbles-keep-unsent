package lol.stag.ob.runtime;

import androidx.compose.runtime.Composer;
import androidx.compose.runtime.CompositionLocalKt;
import androidx.compose.runtime.ProvidableCompositionLocal;
import androidx.compose.runtime.ProvidedValue;
import java.util.Set;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;

/** Paints the bubble of a kept incoming unsent part red. */
public final class UnsentTint {
    private static final ProvidableCompositionLocal<Boolean> red =
        CompositionLocalKt.staticCompositionLocalOf(() -> Boolean.FALSE);
    // Set for each message part as it is composed, on the composing thread.
    private static boolean marked;

    private UnsentTint() {}

    /** Stands in for the stock "is this part retracted" check. */
    public static boolean contains(Set<?> retracted, Object part, boolean fromMe) {
        boolean found = retracted.contains(part);
        marked = found && !fromMe;
        return found;
    }

    public static Function2<Composer, Integer, Unit> wrap(Function2<Composer, Integer, Unit> content) {
        return marked ? new Marked(content) : content;
    }

    public static long fill(long color, Composer composer) {
        if (!Boolean.TRUE.equals(composer.consume(red))) return color;
        // An sRGB Compose color keeps ARGB in its upper half. Stay readable under the theme's text color.
        long light = 3 * ((color >>> 48) & 0xff) + 6 * ((color >>> 40) & 0xff) + ((color >>> 32) & 0xff);
        return (light < 1280 ? 0xFF8C1D18L : 0xFFFFB4ABL) << 32;
    }

    private static final class Marked implements Function2<Composer, Integer, Unit> {
        private final Function2<Composer, Integer, Unit> content;

        Marked(Function2<Composer, Integer, Unit> content) { this.content = content; }

        @Override public Unit invoke(Composer composer, Integer flags) {
            CompositionLocalKt.CompositionLocalProvider(new ProvidedValue<?>[] { red.provides(Boolean.TRUE) },
                content, composer, 0);
            return Unit.INSTANCE;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Marked && ((Marked) other).content == content;
        }

        @Override public int hashCode() { return System.identityHashCode(content); }
    }
}
