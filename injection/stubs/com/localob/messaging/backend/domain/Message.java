package com.localob.messaging.backend.domain;
public interface Message {
    String getChatGuid();
    String getGuid();
    Boolean isFromMe();
}
