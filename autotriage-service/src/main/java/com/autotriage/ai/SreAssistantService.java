package com.autotriage.ai;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SreAssistantService {

    private final ChatGateway chatGateway;

    @Autowired
    public SreAssistantService(ObjectProvider<ChatGateway> chatGatewayProvider) {
        this(chatGatewayProvider.getIfAvailable(UnavailableChatGateway::new));
    }

    public SreAssistantService(ChatGateway chatGateway) {
        this.chatGateway = chatGateway != null ? chatGateway : new UnavailableChatGateway();
    }

    public String answer(String message) {
        return chatGateway.answer(message);
    }

    public String answer(String message, String conversationId) {
        return chatGateway.answer(message, conversationId);
    }
}
