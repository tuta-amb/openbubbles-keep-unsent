package com.localob.messaging.backend.db;
public final class Message implements com.localob.messaging.backend.domain.Message {
    public native String getGuid();
    public native String getChatGuid();
    public native io.objectbox.relation.ToOne<Chat> getChat();
    public native Boolean isFromMe();
    public native java.util.Date getDateCreated();
    public native java.util.Date getDateDelivered();
    public native java.util.Date getDateRead();
    public native long getId();
    public native java.util.Date getDateScheduled();
    public native java.util.Date getDateDeleted();
    public native String getSendingServiceId();
    public native Long getError();
    public native String getErrorMessage();
}
