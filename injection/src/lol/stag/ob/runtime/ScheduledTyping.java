package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.MutableState;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import com.localob.messaging.app.messaging.ScheduledHeaderInfo;
import com.localob.messaging.app.settings.SettingRowsKt;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.db.Database;
import com.localob.messaging.backend.db.Handle;
import com.localob.messaging.backend.db.Message;
import com.localob.messaging.backend.rust.SharedPushStateHandle;
import com.localob.messaging.backend.rustpush.OutgoingContentMapper;
import com.localob.messaging.backend.rustpush.RustSession;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineStart;

/** One explicitly enabled, best-effort native typing prelude. Never schedules or sends the message. */
public final class ScheduledTyping {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final int MAX_ARMS = 32;
    private static final long MAX_FUTURE_MS = 14L * 24 * 60 * 60 * 1000;
    private static final Map<Long, Burst> armed = new HashMap<>();
    private static final MutableState<Integer> revision = SnapshotStateKt.mutableStateOf(0,
        SnapshotStateKt.<Integer>structuralEqualityPolicy());

    private ScheduledTyping() {}

    private static final class Identity {
        final long messageId, chatId, when;
        final String messageGuid, chatGuid, address, sender;

        Identity(Message message, Chat chat, String address) {
            this.messageId = message.getId();
            this.chatId = chat.getId();
            this.when = message.getDateScheduled().getTime();
            this.messageGuid = message.getGuid();
            this.chatGuid = chat.getGuid();
            this.address = address;
            this.sender = chat.getSendingHandle();
        }

        boolean sameMessage(Identity other) {
            return other != null && messageId == other.messageId && chatId == other.chatId && when == other.when &&
                messageGuid.equals(other.messageGuid) && chatGuid.equals(other.chatGuid) && address.equals(other.address) &&
                Objects.equals(sender, other.sender);
        }
    }

    // main thread owns the timer and each arm; only cancelled is read across dispatchers.
    private static final class Burst {
        final Identity id;
        final long startAt;
        final Context context;
        final SharedPushStateHandle session;
        final Runnable start, end, check;
        boolean acknowledged;
        volatile boolean cancelled;

        Burst(Identity id, long startAt, Context context, SharedPushStateHandle session) {
            this.id = id;
            this.startAt = startAt;
            this.context = context;
            this.session = session;
            this.start = () -> start(this);
            this.end = () -> finish(this);
            this.check = () -> check(this);
        }
    }

    static long startTime(long due, int millis) {
        if (millis < 7000 || millis > 12000) throw new IllegalArgumentException("typing duration");
        return due - millis;
    }

    static boolean canStart(long now, long planned, long due) {
        return now >= planned && now - planned <= 650 && due - now >= 7000L && due - now <= 12000L;
    }

    private static String address(Chat chat) {
        if (chat == null || chat.getDateDeleted() != null || chat.isGroup() || !chat.isIMessage() ||
            !Boolean.FALSE.equals(chat.isBlockedFlow().getValue())) return null;
        String result = null;
        for (Handle handle : chat.getHandles()) {
            String value = handle.getAddress();
            if (value == null || value.trim().isEmpty() || result != null) return null;
            result = value;
        }
        return result;
    }

    private static Identity identity(Message message, Chat chat) {
        if (message == null || message.getId() <= 0 || message.getGuid() == null || message.getDateScheduled() == null ||
            message.getDateDeleted() != null || !Boolean.TRUE.equals(message.isFromMe()) ||
            message.getSendingServiceId() != null || message.getErrorMessage() != null ||
            (message.getError() != null && message.getError() != 0L) || chat == null || chat.getId() <= 0 ||
            chat.getGuid() == null || !chat.getGuid().equals(message.getChatGuid())) return null;
        String participant = address(chat);
        return participant == null ? null : new Identity(message, chat, participant);
    }

    private static Chat lookup(Burst arm, boolean checkMessage) {
        try {
            if (RustSession.INSTANCE.getCurrent() != arm.session) return null;
            Chat chat = Database.INSTANCE.getChats().get(arm.id.chatId);
            if (chat == null || !arm.id.chatGuid.equals(chat.getGuid()) || !arm.id.address.equals(address(chat)) ||
                !Objects.equals(arm.id.sender, chat.getSendingHandle())) return null;
            if (!checkMessage) return chat;
            Message message = Database.INSTANCE.getMessages().get(arm.id.messageId);
            return arm.id.sameMessage(identity(message, chat)) ? chat : null;
        } catch (RuntimeException stale) { return null; }
    }

    private static boolean online(Context context) {
        try {
            ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo state = manager == null ? null : manager.getActiveNetworkInfo();
            return state != null && state.isConnected();
        } catch (RuntimeException unavailable) { return false; }
    }

    private static void changed() { revision.setValue(revision.getValue() + 1); }

    private static boolean allowedStart(Chat chat) {
        // Preserve the stock recent-conversation safeguard independently of passive typing preferences.
        try { return chat != null && chat.sentMessageRecently$local_ob_backend_release(); }
        catch (RuntimeException stale) { return false; }
    }

    private static void start(Burst arm) {
        if (armed.get(arm.id.chatId) != arm) return;
        long now = System.currentTimeMillis();
        if (now < arm.startAt && arm.startAt - now <= 1000L) {
            main.postDelayed(arm.start, arm.startAt - now);
            return;
        }
        if (!canStart(now, arm.startAt, arm.id.when) || !online(arm.context) ||
            DisplaySettings.hasRecentTyping(arm.id.chatGuid) || !allowedStart(lookup(arm, true))) {
            finish(arm);
            return;
        }
        transmit(arm, true);
        main.postDelayed(arm.check, 400);
    }

    private static void check(Burst arm) {
        if (armed.get(arm.id.chatId) != arm) return;
        if (System.currentTimeMillis() >= arm.id.when || !online(arm.context) || lookup(arm, true) == null) finish(arm);
        else main.postDelayed(arm.check, 400);
    }

    private static void finish(Burst arm) {
        if (armed.get(arm.id.chatId) != arm) return;
        armed.remove(arm.id.chatId);
        arm.cancelled = true;
        main.removeCallbacks(arm.start);
        main.removeCallbacks(arm.end);
        main.removeCallbacks(arm.check);
        if (arm.acknowledged && !DisplaySettings.hasRecentTyping(arm.id.chatGuid)) transmit(arm, false);
        changed();
    }

    private static void started(Burst arm) {
        main.post(() -> {
            if (armed.get(arm.id.chatId) == arm) arm.acknowledged = true;
            else if (!armed.containsKey(arm.id.chatId) && !DisplaySettings.hasRecentTyping(arm.id.chatGuid)) transmit(arm, false);
        });
    }

    private static void transmit(Burst arm, boolean active) {
        if (!online(arm.context) || RustSession.INSTANCE.getCurrent() != arm.session) return;
        BuildersKt.launch(RustSession.INSTANCE.getScope(), EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
            (unused, next) -> {
                if (active && (arm.cancelled || !canStart(System.currentTimeMillis(), arm.startAt, arm.id.when))) return Unit.INSTANCE;
                Chat chat = lookup(arm, active);
                if (chat == null || (active && !allowedStart(chat)) || DisplaySettings.hasRecentTyping(arm.id.chatGuid))
                    return Unit.INSTANCE;
                Continuation<Unit> result = new Continuation<Unit>() {
                    @Override public CoroutineContext getContext() { return next.getContext(); }
                    @Override public void resumeWith(Object value) {
                        try { ResultKt.throwOnFailure(value); if (active) started(arm); }
                        catch (Exception ignored) { /* Native Send Later is independent. */ }
                        next.resumeWith(Unit.INSTANCE);
                    }
                };
                try {
                    // The per-message opt-in targets this one route, independent of passive typing settings.
                    Object sent = OutgoingContentMapper.INSTANCE.setTyping(arm.session, chat, active, result);
                    if (sent == IntrinsicsKt.getCOROUTINE_SUSPENDED()) return sent;
                    if (active) started(arm);
                } catch (Exception ignored) { /* Never retry a stale presence signal. */ }
                return Unit.INSTANCE;
            });
    }

    private static void toggle(Identity id, Context context) {
        Burst prior = armed.get(id.chatId);
        if (prior != null) {
            if (prior.id.sameMessage(id)) finish(prior);
            else new AlertDialog.Builder(context).setMessage("Turn off the other typing prelude in this conversation first.")
                .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(context).setTitle("Enable typing prelude?")
            .setMessage("Show typing for about 7–12 seconds before this scheduled iMessage, even if typing indicators are off. " +
                "Keep OpenBubbles running and online. If the prelude is missed, the message still sends on schedule.")
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton("Enable", (dialog, which) -> {
                long now = System.currentTimeMillis();
                // Allow brief handler/dispatcher jitter without dropping below seven seconds.
                int millis = ThreadLocalRandom.current().nextInt(7650, 12001);
                long startAt = startTime(id.when, millis);
                SharedPushStateHandle session = RustSession.INSTANCE.getCurrent();
                if (id.when - now > MAX_FUTURE_MS || startAt - now < 1000L || session == null ||
                    armed.size() >= MAX_ARMS || armed.containsKey(id.chatId)) {
                    new AlertDialog.Builder(context).setMessage("Typing prelude was not enabled. Your scheduled send is unchanged.")
                        .setPositiveButton("OK", null).show();
                    return;
                }
                Burst arm = new Burst(id, startAt, context.getApplicationContext(), session);
                if (lookup(arm, true) == null) {
                    new AlertDialog.Builder(context).setMessage("The scheduled message changed. Typing prelude was not enabled.")
                        .setPositiveButton("OK", null).show();
                    return;
                }
                armed.put(id.chatId, arm);
                main.postDelayed(arm.start, startAt - now);
                main.postDelayed(arm.end, id.when - now);
                changed();
            }).show();
    }

    public static void compose(ScheduledHeaderInfo info, Composer composer) {
        composer.startReplaceGroup(1983153370);
        revision.getValue();
        List<?> batch = info.getBatch();
        Identity id = null;
        try {
            if (batch.size() == 1 && batch.get(0) instanceof Message) {
                Message message = (Message) batch.get(0);
                id = identity(message, message.getChat().getTarget());
            }
        } catch (RuntimeException stale) { /* A detached DB row has no safely confirmed route. */ }
        if (id != null) row(id, composer);
        composer.endReplaceGroup();
    }

    private static void row(Identity id, Composer composer) {
        Context context = composer.consume(AndroidCompositionLocals_androidKt.getLocalContext());
        Burst prior = armed.get(id.chatId);
        boolean enabled = prior != null && prior.id.sameMessage(id);
        renderRow(enabled, () -> { toggle(id, context); return Unit.INSTANCE; }, composer);
    }

    public static void renderRow(boolean enabled, kotlin.jvm.functions.Function0<Unit> onClick, Composer composer) {
        SettingRowsKt.SettingLink("Typing prelude", enabled ? "On for this send (best effort)" : "Off for this send",
            null, onClick, composer, 0, 4);
    }
}
