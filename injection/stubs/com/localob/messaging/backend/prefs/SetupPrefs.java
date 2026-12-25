package com.localob.messaging.backend.prefs;
import kotlinx.coroutines.flow.StateFlow;
public final class SetupPrefs {
    public static final SetupPrefs INSTANCE = null;
    public native boolean getSendReadReceipts();
    public native boolean getAutoDownloadAttachments();
    public native StateFlow<Boolean> getSendReadReceiptsFlow();
}
