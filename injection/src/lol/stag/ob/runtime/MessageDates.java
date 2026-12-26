package lol.stag.ob.runtime;

import androidx.compose.runtime.MutableState;
import androidx.compose.runtime.SnapshotStateKt;
import java.text.DateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

public final class MessageDates {
    private MessageDates() {}

    // Status lines tapped open (or shut), by message. Touched only on the UI thread.
    private static final Set<String> toggled = new HashSet<>();
    private static final MutableState<Integer> revision = SnapshotStateKt.mutableStateOf(0,
        SnapshotStateKt.<Integer>structuralEqualityPolicy());

    /** A tap on the status line flips whatever a tap on the bubble set. */
    public static boolean expanded(com.localob.messaging.backend.domain.Message message, boolean stock) {
        revision.getValue(); // recompose the line when it is tapped
        return stock ^ toggled.contains(message.getGuid());
    }

    public static Function0<Unit> toggle(com.localob.messaging.backend.domain.Message message) {
        return () -> {
            String guid = message.getGuid();
            if (!toggled.remove(guid)) toggled.add(guid);
            revision.setValue(revision.getValue() + 1);
            return Unit.INSTANCE;
        };
    }

    public static String outgoing(com.localob.messaging.backend.domain.Message message, boolean expanded, String stock) {
        if (!expanded || stock == null || stock.startsWith("Sending") ||
            !(message instanceof com.localob.messaging.backend.db.Message)) return stock;
        com.localob.messaging.backend.db.Message record = (com.localob.messaging.backend.db.Message) message;
        String dates = lines(record.getDateCreated(), record.getDateDelivered(), record.getDateRead());
        return dates.isEmpty() ? stockWithoutClock(stock) : dates;
    }

    public static String incoming(com.localob.messaging.backend.domain.Message message, String stock) {
        if (!(message instanceof com.localob.messaging.backend.db.Message)) return stockWithoutClock(stock);
        com.localob.messaging.backend.db.Message record = (com.localob.messaging.backend.db.Message) message;
        // This is the sender's timestamp, not this device's local arrival or local-read time.
        return lines(record.getDateCreated(), null, null);
    }

    static String lines(Date sent, Date delivered, Date read) {
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        StringBuilder text = new StringBuilder();
        append(text, format, "Sent", sent);
        append(text, format, "Delivered", delivered);
        append(text, format, "Read", read);
        return text.toString();
    }

    private static void append(StringBuilder text, DateFormat format, String label, Date date) {
        if (date == null || date.getTime() <= 0) return;
        if (text.length() > 0) text.append('\n');
        text.append(label).append(": ").append(format.format(date));
    }

    private static String stockWithoutClock(String stock) {
        if (stock == null) return null;
        if (stock.startsWith("Delivered Quietly")) return "Delivered Quietly";
        if (stock.startsWith("Delivered")) return "Delivered";
        if (stock.startsWith("Read")) return "Read";
        if (stock.startsWith("Sent")) return "Sent";
        return "";
    }
}
