package com.autotriage.ai;

public record ChatResponse(
        String answer,
        String conversationId
) {
    public ChatResponse(String answer) {
        this(answer, null);
    }
}
