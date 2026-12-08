package com.autotriage.ai;

public interface ChatGateway {

    default String answer(String message) {
        return answer(message, null);
    }

    String answer(String message, String conversationId);
}
