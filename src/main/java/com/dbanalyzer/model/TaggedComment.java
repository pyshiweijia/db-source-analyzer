package com.dbanalyzer.model;

public record TaggedComment(String text, CommentOrigin origin) {

    public enum CommentOrigin {
        NATIVE("原生"), INFERRED("推断");

        private final String label;
        CommentOrigin(String label) { this.label = label; }
        public String getLabel() { return label; }
    }

    public String display() {
        if (text == null || text.isBlank()) return "";
        return "[" + origin.getLabel() + "] " + text;
    }
}
