package com.localob.messaging.backend.db;

public final class Chat implements com.localob.messaging.backend.domain.Chat {
    public native Boolean isRpSms();
    public native long getId();
    public native boolean isIMessage();
    public native boolean sentMessageRecently$local_ob_backend_release();
    public native kotlinx.coroutines.flow.StateFlow<Boolean> isBlockedFlow();
    public native String getSendingHandle();
    public native java.util.Date getDateDeleted();
    public native boolean isGroup();
    public native Boolean getAutoSendReadReceipts();
    public native kotlinx.coroutines.flow.StateFlow<Boolean> getReadReceiptsFlow();
    public native io.objectbox.relation.ToOne<Message> getDbLatestMessage();
    public native String getGuid();
    public native Object setTyping(boolean typing, kotlin.coroutines.Continuation<?> continuation);
    public native io.objectbox.relation.ToMany<Handle> getHandles();
}
