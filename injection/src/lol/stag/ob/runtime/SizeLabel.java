package lol.stag.ob.runtime;

import com.localob.messaging.backend.db.Attachment;

/** The subtitle of an attachment that is not on this phone yet, with its size when the message gave one. */
public final class SizeLabel {
    private SizeLabel() {}

    public static String download(com.localob.messaging.backend.domain.Attachment attachment) {
        return with("Tap to download", attachment);
    }

    public static String retry(com.localob.messaging.backend.domain.Attachment attachment) {
        return with("Tap to retry", attachment);
    }

    private static String with(String action, com.localob.messaging.backend.domain.Attachment attachment) {
        if (!(attachment instanceof Attachment)) return action;
        Long bytes = ((Attachment) attachment).getTotalBytes();
        if (bytes == null || bytes <= 0) return action;
        return action + " \u00b7 " + format(bytes);
    }

    /** The units the stock app shows once the file is downloaded. */
    private static String format(long bytes) {
        if (bytes >= 1048576) return String.format("%.1f MB", bytes / 1048576.0);
        if (bytes >= 1024) return String.format("%.0f KB", bytes / 1024.0);
        return bytes + " B";
    }
}
