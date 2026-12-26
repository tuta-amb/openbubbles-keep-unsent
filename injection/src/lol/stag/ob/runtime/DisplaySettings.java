package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.MutableState;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import com.localob.messaging.app.settings.SettingRowsKt;
import com.localob.messaging.backend.domain.Chat;
import kotlin.Unit;
import kotlin.coroutines.Continuation;

public final class DisplaySettings {
    private static final String TYPING_DEFAULT = "typing_default";
    private static final String LINK_PREVIEWS = "link_previews";
    private static final String TYPING_CHAT = "typing_chat:";
    private static final String HIDE_WALLPAPER = "hide_wallpaper:";
    private static final int DEFAULT = 0, ON = 1, OFF = 2;
    private static volatile SharedPreferences prefs;
    private static final ThreadLocal<Chat> approvedMergedTarget = new ThreadLocal<>();
    private DisplaySettings() {}

    private static volatile Context context;

    public static void init(Context app) {
        context = app;
        prefs = app.getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE);
    }

    // Only the UI reads/writes this snapshot on the main thread. The outgoing hook reads
    // SharedPreferences directly, whose in-memory values are immediately visible after apply().
    private static final class Ui {
        static final MutableState<Integer> revision = SnapshotStateKt.mutableStateOf(0,
            SnapshotStateKt.<Integer>structuralEqualityPolicy());
    }

    static SharedPreferences store() { return prefs; }
    static Context app() { return context; }
    static void observe() { Ui.revision.getValue(); }
    static void invalidate() { Ui.revision.setValue(Ui.revision.getValue() + 1); }

    private static boolean toggle(String name) {
        SharedPreferences store = prefs;
        return store != null && store.getBoolean(name, false);
    }

    private static boolean hasChat(String guid) { return guid != null && !guid.isEmpty(); }

    private static int typingOverride(String guid) {
        SharedPreferences store = prefs;
        return store != null && hasChat(guid) ? store.getInt(TYPING_CHAT + guid, DEFAULT) : DEFAULT;
    }

    static boolean typingFor(String guid) {
        switch (typingOverride(guid)) {
            case ON: return true;
            case OFF: return false;
            default: return toggle(TYPING_DEFAULT);
        }
    }

    static void setTypingFor(String guid, int choice) {
        SharedPreferences store = prefs;
        if (store == null || !hasChat(guid)) return;
        SharedPreferences.Editor edit = store.edit();
        if (choice == ON || choice == OFF) edit.putInt(TYPING_CHAT + guid, choice);
        else edit.remove(TYPING_CHAT + guid);
        edit.apply();
        Ui.revision.setValue(Ui.revision.getValue() + 1);
    }

    private static void setToggle(String name, boolean enabled) {
        SharedPreferences store = prefs;
        if (store == null) return;
        store.edit().putBoolean(name, enabled).apply();
        Ui.revision.setValue(Ui.revision.getValue() + 1);
    }

    public static boolean sendTyping(Chat chat) {
        return approvedMergedTarget.get() == chat || typingFor(chat.getGuid());
    }

    private static final java.util.Map<String, Long> liveTyping = new java.util.LinkedHashMap<>();

    public static boolean allowTyping(Chat chat, boolean active) {
        boolean allowed = sendTyping(chat);
        if (allowed && chat instanceof com.localob.messaging.backend.db.Chat && hasChat(chat.getGuid())) {
            synchronized (liveTyping) {
                if (active) liveTyping.put(chat.getGuid(), android.os.SystemClock.elapsedRealtime());
                else liveTyping.remove(chat.getGuid());
                while (liveTyping.size() > 64) liveTyping.remove(liveTyping.keySet().iterator().next());
            }
        }
        return allowed;
    }

    static boolean hasRecentTyping(String guid) {
        synchronized (liveTyping) {
            Long stamp = liveTyping.get(guid);
            return stamp != null && android.os.SystemClock.elapsedRealtime() - stamp < 15_000;
        }
    }

    // A merged chat's own preference wins over its current backing route. The stock merged
    // coroutine dispatch invokes the DB chat synchronously. The exception is scoped to that exact
    // target and removed before suspension, so it cannot leak to another conversation.
    public static Object mergedTyping(Chat chat, boolean typing, Continuation<?> continuation) {
        Chat prior = approvedMergedTarget.get();
        approvedMergedTarget.set(chat);
        try {
            return chat.setTyping(typing, continuation);
        } finally {
            if (prior == null) approvedMergedTarget.remove();
            else approvedMergedTarget.set(prior);
        }
    }

    public static String wallpaperFor(String wallpaper, Chat chat) {
        Ui.revision.getValue();
        String guid = chat.getGuid();
        return hasChat(guid) && toggle(HIDE_WALLPAPER + guid) ? null : wallpaper;
    }

    public static boolean showLinkPreviews() {
        Ui.revision.getValue();
        return toggle(LINK_PREVIEWS);
    }

    private static void switchRow(int key, String title, String description, String preference,
                                  Composer composer) {
        composer.startReplaceGroup(key);
        Ui.revision.getValue();
        SettingRowsKt.SettingSwitch(title, description, toggle(preference), true, checked -> {
            setToggle(preference, checked);
            return Unit.INSTANCE;
        }, composer, 0, 0);
        composer.endReplaceGroup();
    }

    public static void typingDefaultRow(Composer composer) {
        switchRow(1789535211, "Send typing indicators", "Default for conversations without an override.",
            TYPING_DEFAULT, composer);
    }

    public static void linkPreviewRow(Composer composer) {
        switchRow(1789535212, "Show link previews", "When off, show a plain, tappable link instead.",
            LINK_PREVIEWS, composer);
    }

    static final String DOWNLOAD_WIFI_ONLY = "download_wifi_only";

    static boolean downloadWifiOnly() { return toggle(DOWNLOAD_WIFI_ONLY); }

    public static void wifiDownloadRow(Composer composer) {
        switchRow(1789535215, "Auto-download on Wi-Fi only",
            "Cellular and metered networks wait for a tap. Android Data Saver always pauses auto-download.",
            DOWNLOAD_WIFI_ONLY, composer);
    }

    public static void versionRow(Composer composer) {
        composer.startReplaceGroup(1789535216);
        SettingRowsKt.SettingLink("Patch version", PatchVersion.VALUE, null, () -> Unit.INSTANCE, composer, 0, 4);
        composer.endReplaceGroup();
    }

    public static void wallpaperRow(Chat chat, Composer composer) {
        String guid = chat.getGuid();
        if (hasChat(guid)) switchRow(1789535213, "Hide conversation wallpaper",
            "Only affects this conversation on this device.", HIDE_WALLPAPER + guid, composer);
    }

    public static void typingChatRow(Chat chat, Composer composer) {
        composer.startReplaceGroup(1789535214);
        Ui.revision.getValue();
        String guid = chat.getGuid();
        if (hasChat(guid)) {
            Context context = composer.consume(AndroidCompositionLocals_androidKt.getLocalContext());
            int choice = typingOverride(guid);
            String inherited = typingFor(guid) ? "On" : "Off";
            String[] choices = { "Use default (" + (toggle(TYPING_DEFAULT) ? "On" : "Off") + ")", "On", "Off" };
            SettingRowsKt.SettingLink("Send typing indicators",
                choice == DEFAULT ? "Default (" + inherited + ")" : inherited, null, () -> {
                    new AlertDialog.Builder(context).setTitle("Send typing indicators")
                        .setSingleChoiceItems(choices, choice, (dialog, selected) -> {
                            setTypingFor(guid, selected);
                            dialog.dismiss();
                        }).setNegativeButton(android.R.string.cancel, null).show();
                    return Unit.INSTANCE;
                }, composer, 0, 4);
        }
        composer.endReplaceGroup();
    }
}
