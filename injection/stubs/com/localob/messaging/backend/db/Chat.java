package com.localob.messaging.backend.db;

public final class Chat implements com.localob.messaging.backend.domain.Chat {
    public native Boolean isRpSms();
    public native io.objectbox.relation.ToMany<Handle> getHandles();
}
