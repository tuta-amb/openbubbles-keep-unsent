package androidx.compose.ui.platform;
import androidx.compose.runtime.ProvidableCompositionLocal;
import androidx.compose.ui.unit.Density;
public final class CompositionLocalsKt {
    public static native ProvidableCompositionLocal<Density> getLocalDensity();
}
