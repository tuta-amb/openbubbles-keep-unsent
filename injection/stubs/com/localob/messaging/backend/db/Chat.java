package com.localob.messaging.backend.db;

public final class Chat implements com.localob.messaging.backend.domain.Chat {
    public native Boolean isRpSms();
    public native boolean isGroup();
    public native Boolean getAutoSendReadReceipts();
    public native kotlinx.coroutines.flow.StateFlow<Boolean> getReadReceiptsFlow();
    public native io.objectbox.relation.ToOne<Message> getDbLatestMessage();
    public native String getGuid();
    public native io.objectbox.relation.ToMany<Handle> getHandles();
}
