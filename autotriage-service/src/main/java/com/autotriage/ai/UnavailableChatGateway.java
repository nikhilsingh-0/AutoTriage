package com.autotriage.ai;

import com.autotriage.exception.ChatUnavailableException;

class UnavailableChatGateway implements ChatGateway {

    @Override
    public String answer(String message) {
        return answer(message, null);
    }

    @Override
    public String answer(String message, String conversationId) {
        throw new ChatUnavailableException("AI chat is not configured for this environment");
    }
}
