package lol.stag.ob.runtime;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import androidx.compose.ui.platform.AndroidCompositionLocals_androidKt;
import com.localob.messaging.app.messaging.MessageActionItem;
import com.localob.messaging.app.messaging.ReactionTarget;
import com.localob.messaging.ui.resources.Drawable0_commonMainKt;
import com.localob.messaging.ui.resources.Drawable1_commonMainKt;
import com.localob.messaging.ui.resources.Res;
import java.util.ArrayList;
import java.util.List;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import androidx.compose.runtime.Composer;
import android.os.SystemClock;
import com.localob.messaging.backend.db.Chat;
import com.localob.messaging.backend.db.Handle;
import com.localob.messaging.backend.domain.Message;
import com.localob.messaging.backend.domain.MergedChat;
import com.localob.messaging.backend.rust.CertifiedContext;
import com.localob.messaging.backend.rust.MessageInst;
import com.localob.messaging.backend.rust.MessageType;
import com.localob.messaging.backend.rust.PushChatMessage;
import com.localob.messaging.backend.rust.SharedPushStateHandle;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import com.localob.messaging.backend.rustpush.ReceiptSender;
import com.localob.messaging.backend.rustpush.RustSession;
import java.util.UUID;
import kotlin.ResultKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.functions.Function0;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineStart;

public final class ManualReceipt {
    private ManualReceipt() {}

    // Scoped to the initial synchronous portion of the stock sender. It copies this GUID into
    // its coroutine state before its first suspension. There is no override when reading normally.
    private static final ThreadLocal<Target> manualTarget = new ThreadLocal<>();
    private static final ThreadLocal<Pending> manualDelivery = new ThreadLocal<>();
    private static final long TTL_MS = 15 * 60_000L;
    private static final Map<String, Pending> pending = new LinkedHashMap<>();
    private static final String SENT_READ = "receipt_sent_read:";
    private static final String SENT_DELIVERED = "receipt_sent_delivered:";

    // The long-press menu being composed. Bound at the top of each composition, on the composing thread.
    private static ReactionTarget menuTarget;
    private static Function0<?> menuDismiss;
    private static com.localob.messaging.backend.domain.Chat menuChat;

    public static void bindMenu(ReactionTarget target, Function0<?> dismiss) {
        menuTarget = target;
        menuDismiss = dismiss;
    }

    public static void bindMenuChat(com.localob.messaging.backend.domain.Chat chat) { menuChat = chat; }

    private static final class Pending {
        final MessageInst event;
        final SharedPushStateHandle session;
        final String chat;
        final long stored = SystemClock.elapsedRealtime();
        Pending(MessageInst event, SharedPushStateHandle session, String chat) {
            this.event = event;
            this.session = session;
            this.chat = chat;
        }
    }

    private static String key(String guid) { return guid.toUpperCase(Locale.ROOT); }

    /** Preserve transport certification. Only change whether the sender sees delivery. */
    public static boolean notifyDelivery(MessageInst event, Chat chat, boolean requested,
                                         CertifiedContext certification, SharedPushStateHandle session) {
        Pending manual = manualDelivery.get();
        if (manual != null && manual.event == event) {
            return requested && session == manual.session &&
                (manual.chat == null || (chat != null && manual.chat.equals(chat.getGuid())));
        }
        if (!requested) return false;
        if (ReceiptModes.effective(chat) != ReceiptModes.NONE) return true;
        // Current Apple devices ask for certified delivery, so those messages must be held too.
        if (session != null && (chat == null || !chat.isGroup()) &&
            !event.getVerificationFailed() && event.getId() != null && event.getSender() != null &&
            event.getMessage() instanceof PushChatMessage.Message &&
            ((PushChatMessage.Message) event.getMessage()).getV1().getService() instanceof MessageType.IMessage) {
            synchronized (pending) {
                prune();
                pending.put(key(event.getId()), new Pending(event, session, chat == null ? null : chat.getGuid()));
                while (pending.size() > 64) pending.remove(pending.keySet().iterator().next());
            }
        }
        return false;
    }

    /**
     * The certification was already answered, without notifying the sender, when the message arrived.
     * A manual "Mark delivered" sends the ordinary delivered receipt instead of answering it again.
     */
    public static CertifiedContext certification(MessageInst event, CertifiedContext stock) {
        Pending manual = manualDelivery.get();
        return manual != null && manual.event == event ? null : stock;
    }

    private static void prune() {
        long cutoff = SystemClock.elapsedRealtime() - TTL_MS;
        pending.values().removeIf(value -> value.stored < cutoff);
    }

    private static Pending pendingFor(Target target, SharedPushStateHandle session, boolean consume) {
        synchronized (pending) {
            prune();
            String id = key(target.guid);
            Pending entry = pending.get(id);
            if (entry == null || entry.session != session ||
                (entry.chat != null && !entry.chat.equals(target.chat.getGuid()))) return null;
            return consume ? pending.remove(id) : entry;
        }
    }

    private static SharedPushStateHandle sessionOrNull() {
        try { return RustSession.INSTANCE.requireCurrent(); }
        catch (RuntimeException unavailable) { return null; }
    }

    private static final class Target {
        final Chat chat;
        final String guid;
        Target(Chat chat, String guid) { this.chat = chat; this.guid = guid; }
    }

    public static String receiptGuid(Chat chat) {
        Target override = manualTarget.get();
        if (override != null && override.chat == chat) return override.guid;
        com.localob.messaging.backend.db.Message latest = chat.getDbLatestMessage().getTarget();
        return latest == null ? null : latest.getGuid();
    }

    /** Adds the manual receipt actions to the long-press menu of an eligible received iMessage. */
    public static List<?> menu(List<?> stock, Composer composer) {
        ReactionTarget pressed = menuTarget;
        Function0<?> dismiss = menuDismiss;
        if (pressed == null || menuChat == null) return stock;
        Message message = pressed.getMessage();
        Chat chat = resolveChat(menuChat, message);
        if (chat == null || !Boolean.FALSE.equals(message.isFromMe())) return stock;
        DisplaySettings.observe();
        int mode = ReceiptModes.effective(chat);
        Target target = mode != ReceiptModes.READ ? verifiedTarget(chat, message) : null;
        if (target == null) return stock;
        Context context = composer.consume(AndroidCompositionLocals_androidKt.getLocalContext()).getApplicationContext();
        List<Object> items = new ArrayList<>(stock);
        SharedPreferences sent = sentReceipts(context);
        // A sent receipt cannot be taken back, so its action stays visible but greyed out.
        if (sent.getBoolean(SENT_READ + target.guid, false)) {
            items.add(new MessageActionItem("Read receipt sent",
                Drawable1_commonMainKt.getIc_visibility(Res.drawable.INSTANCE), false, () -> Unit.INSTANCE));
            return items;
        }
        items.add(new MessageActionItem("Send read receipt",
            Drawable1_commonMainKt.getIc_visibility(Res.drawable.INSTANCE), true, () -> {
                dismiss.invoke();
                BuildersKt.launch(RustSession.INSTANCE.getScope(), EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                    (unused, continuation) -> send(context, chat, message, target.guid, continuation));
                return Unit.INSTANCE;
            }));
        if (mode != ReceiptModes.NONE) return items;
        if (sent.getBoolean(SENT_DELIVERED + target.guid, false)) {
            items.add(new MessageActionItem("Marked delivered",
                Drawable0_commonMainKt.getIc_check(Res.drawable.INSTANCE), false, () -> Unit.INSTANCE));
        } else if (pendingFor(target, sessionOrNull(), false) != null) {
            items.add(new MessageActionItem("Mark delivered",
                Drawable0_commonMainKt.getIc_check(Res.drawable.INSTANCE), true, () -> {
                    dismiss.invoke();
                    BuildersKt.launch(RustSession.INSTANCE.getScope(), EmptyCoroutineContext.INSTANCE, CoroutineStart.DEFAULT,
                        (unused, continuation) -> sendDelivered(context, chat, message, target.guid, continuation));
                    return Unit.INSTANCE;
                }));
        }
        return items;
    }

    private static SharedPreferences sentReceipts(Context context) {
        return context.getSharedPreferences("openbubbles_patch_settings", Context.MODE_PRIVATE);
    }

    private static Object finished(Context context, String text) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show());
        return Unit.INSTANCE;
    }

    /** Reports the outcome of a native send, which completes on a background thread. */
    private static Continuation<Unit> reporting(Context context, Continuation<? super Unit> next,
                                                String sentKey, String sent, String failed) {
        return new Continuation<Unit>() {
            @Override public CoroutineContext getContext() { return next.getContext(); }
            @Override public void resumeWith(Object result) {
                try {
                    ResultKt.throwOnFailure(result);
                    sentReceipts(context).edit().putBoolean(sentKey, true).apply();
                    finished(context, sent);
                } catch (Exception e) {
                    Log.w("OpenBubblesPatches", failed);
                    finished(context, failed);
                }
                next.resumeWith(Unit.INSTANCE);
            }
        };
    }

    private static Chat resolveChat(com.localob.messaging.backend.domain.Chat displayed, Message message) {
        if (displayed instanceof Chat) return (Chat) displayed;
        // In a merged view, resolve from the displayed record, not the currently selected send route.
        if (!(displayed instanceof MergedChat) || !(message instanceof com.localob.messaging.backend.db.Message)) return null;
        Chat source = ((com.localob.messaging.backend.db.Message) message).getChat().getTarget();
        if (source == null || source.getGuid() == null || !((MergedChat) displayed).getGuids().contains(source.getGuid())) return null;
        return source;
    }

    private static Target verifiedTarget(Chat chat, Message message) {
        if (!Boolean.FALSE.equals(message.isFromMe()) || chat.isGroup() || Boolean.TRUE.equals(chat.isRpSms())) return null;
        String chatId = chat.getGuid();
        String guid = message.getGuid();
        if (chatId == null || !chatId.equals(message.getChatGuid()) || guid == null || guid.length() != 36) return null;
        try {
            if (!UUID.fromString(guid).toString().equalsIgnoreCase(guid)) return null;
            int addresses = 0;
            for (Handle handle : chat.getHandles()) {
                String address = handle.getAddress();
                // The stock sender counts every non-null participant address.
                if (address != null && (++addresses > 1 || address.trim().isEmpty())) return null;
            }
            return addresses == 1 ? new Target(chat, guid) : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static Object send(Context context, Chat chat, Message message, String expectedGuid,
                               Continuation<? super Unit> continuation) {
        String failed = "Read receipt was not sent";
        if (ReceiptModes.effective(chat) == ReceiptModes.READ) return finished(context, "Read receipts are automatic here");
        Target verified = verifiedTarget(chat, message);
        if (verified == null || !expectedGuid.equals(verified.guid) || manualTarget.get() != null)
            return finished(context, failed);
        try {
            manualTarget.set(verified);
            Object result = ReceiptSender.INSTANCE.sendReadReceipt(RustSession.INSTANCE.requireCurrent(), chat, true,
                reporting(context, continuation, SENT_READ + expectedGuid, "Read receipt sent", failed));
            // The native send always suspends. Returning at once means the stock sender skipped it.
            if (result != IntrinsicsKt.getCOROUTINE_SUSPENDED()) return finished(context, failed);
            return result;
        } catch (Exception e) {
            Log.w("OpenBubblesPatches", failed);
            return finished(context, failed);
        } finally {
            manualTarget.remove();
        }
    }

    private static Object sendDelivered(Context context, Chat chat, Message message, String guid,
                                        Continuation<? super Unit> continuation) {
        String failed = "Delivery receipt was not sent";
        if (ReceiptModes.effective(chat) != ReceiptModes.NONE || manualDelivery.get() != null)
            return finished(context, failed);
        Target target = verifiedTarget(chat, message);
        if (target == null || !guid.equals(target.guid)) return finished(context, failed);
        SharedPushStateHandle session = sessionOrNull();
        if (session == null) return finished(context, failed);
        Pending entry = pendingFor(target, session, true);
        if (entry == null) return finished(context, failed);
        DisplaySettings.invalidate();
        try {
            manualDelivery.set(entry);
            Object result = ReceiptSender.INSTANCE.markCertified(session, entry.event,
                reporting(context, continuation, SENT_DELIVERED + guid, "Marked delivered", failed));
            if (result != IntrinsicsKt.getCOROUTINE_SUSPENDED()) return finished(context, failed);
            return result;
        } catch (Exception e) {
            Log.w("OpenBubblesPatches", failed);
            return finished(context, failed);
        } finally {
            manualDelivery.remove();
        }
    }
}
