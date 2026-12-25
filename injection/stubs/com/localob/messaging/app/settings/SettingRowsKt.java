package com.localob.messaging.app.settings;
import androidx.compose.runtime.Composer;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import org.jetbrains.compose.resources.DrawableResource;
public final class SettingRowsKt {
    public static native void SettingSwitch(String title, String subtitle, boolean checked,
        boolean enabled, Function1<Boolean, Unit> onChange, Composer composer, int flags, int defaults);
    public static native void SettingLink(String title, String subtitle, DrawableResource icon,
        Function0<Unit> onClick, Composer composer, int flags, int defaults);
}
