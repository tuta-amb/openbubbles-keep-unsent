package com.localob.messaging.backend.rust;
public interface PushChatMessage {
    final class Message implements PushChatMessage { public native NormalMessage getV1(); }
}
