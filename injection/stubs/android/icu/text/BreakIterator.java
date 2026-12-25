package android.icu.text;
public abstract class BreakIterator {
    public static native BreakIterator getCharacterInstance(java.util.Locale locale);
    public native void setText(String value);
    public native boolean isBoundary(int offset);
}
