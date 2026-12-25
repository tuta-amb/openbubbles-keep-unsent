package androidx.compose.runtime;
public abstract class ProvidableCompositionLocal<T> extends CompositionLocal<T> {
    public final native ProvidedValue<T> provides(T value);
}
