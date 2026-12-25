package com.localob.messaging.backend.db;
public final class Database {
    public static Database INSTANCE;
    public native io.objectbox.Box<Message> getMessages();
    public native io.objectbox.Box<Chat> getChats();
}
