package com.localob.messaging.backend.rust;
public final class MessageInst {
    public native String getId();
    public native String getSender();
    public native PushChatMessage getMessage();
    public native boolean getVerificationFailed();
}
