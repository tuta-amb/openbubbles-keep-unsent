package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.compose.runtime.Composer;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import com.localob.messaging.app.settings.SettingRowsKt;
import com.localob.messaging.backend.domain.Chat;
import com.localob.messaging.backend.domain.MergedChat;
import com.localob.messaging.backend.prefs.SetupPrefs;
import kotlin.Unit;

public final class ReceiptModes {
    static final int FOLLOW = 0, NONE = 1, DELIVERED = 2, READ = 3;
    private static final int MIGRATE = -1;
    private static final String GLOBAL = "receipt_mode";
    private static final String PER_CHAT = "receipt_mode_chat:";
    private static final String[] LABELS = {"Follow default", "No receipts", "Delivery receipts only", "Delivery + read receipts"};

    private ReceiptModes() {}

    private static int global() {
        int stock = SetupPrefs.INSTANCE.getSendReadReceipts() ? READ : DELIVERED;
        SharedPreferences store = DisplaySettings.store();
        int selected = store == null ? stock : store.getInt(GLOBAL, stock);
        return selected >= NONE && selected <= READ ? selected : stock;
    }

    private static int choice(String guid, Boolean old) {
        SharedPreferences store = DisplaySettings.store();
        int saved = store == null || guid == null ? MIGRATE : store.getInt(PER_CHAT + guid, MIGRATE);
        if (saved >= FOLLOW && saved <= READ) return saved;
        // Don't turn previously disabled read receipts back on during an upgrade.
        return old == null ? FOLLOW : old ? READ : DELIVERED;
    }

    static int effective(com.localob.messaging.backend.db.Chat chat) {
        int selected = chat == null ? FOLLOW : choice(chat.getGuid(), chat.getAutoSendReadReceipts());
        return selected == FOLLOW ? global() : selected;
    }

    public static Boolean autoRead(com.localob.messaging.backend.db.Chat chat) {
        return effective(chat) == READ;
    }

    private static void select(Chat chat, int selected) {
        SharedPreferences store = DisplaySettings.store();
        if (store == null || selected < FOLLOW || selected > READ) return;
        SharedPreferences.Editor edit = store.edit();
        if (chat == null) {
            if (selected == FOLLOW) return;
            edit.putInt(GLOBAL, selected);
        } else {
            String guid = chat.getGuid();
            if (guid == null || guid.isEmpty()) return;
            if (chat instanceof MergedChat) {
                for (String source : ((MergedChat) chat).getGuids()) {
                    if (source != null && !source.isEmpty()) edit.putInt(PER_CHAT + source, selected);
                }
            }
            // Store Follow explicitly: it overrides an old stock per-chat setting.
            edit.putInt(PER_CHAT + guid, selected);
        }
        edit.apply();
        DisplaySettings.invalidate();
    }

    private static void row(Chat chat, Composer composer, int key) {
        composer.startReplaceGroup(key);
        DisplaySettings.observe();
        String guid = chat == null ? null : chat.getGuid();
        if (chat == null || (guid != null && !guid.isEmpty())) {
            int defaultMode = global();
            Boolean legacy = chat == null ? null : chat.getReadReceiptsFlow().getValue();
            int selected = chat == null ? defaultMode : choice(guid, legacy);
            String[] options = chat == null ? new String[]{LABELS[1], LABELS[2], LABELS[3]} : LABELS.clone();
            if (chat != null) options[0] += " (" + LABELS[defaultMode] + ")";
            int index = chat == null ? selected - 1 : selected;
            Context context = composer.consume(AndroidCompositionLocals_androidKt.getLocalContext());
            SettingRowsKt.SettingLink("Send receipts", options[index], null, () -> {
                new AlertDialog.Builder(context).setTitle("Send receipts")
                    .setSingleChoiceItems(options, index, (dialog, picked) -> {
                        select(chat, chat == null ? picked + 1 : picked);
                        dialog.dismiss();
                    }).setNegativeButton(android.R.string.cancel, null).show();
                return Unit.INSTANCE;
            }, composer, 0, 4);
        }
        composer.endReplaceGroup();
    }

    public static void globalRow(Composer composer) { row(null, composer, 1993143070); }
    public static void chatRow(Chat chat, Composer composer) { row(chat, composer, 1993143071); }
}
