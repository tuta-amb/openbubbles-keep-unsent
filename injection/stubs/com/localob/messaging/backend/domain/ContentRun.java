package com.localob.messaging.backend.domain;
public interface ContentRun {
    final class Text implements ContentRun {
        public Text(String text, RunFormat format) {}
        public native String getText();
        public native RunFormat getFormat();
    }
    final class Mention implements ContentRun {
        public native String getDisplayText();
    }
    final class OutgoingEmojiImage implements ContentRun {}
}
