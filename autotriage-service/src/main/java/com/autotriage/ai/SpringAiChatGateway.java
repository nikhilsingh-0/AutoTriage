package com.autotriage.ai;

import com.autotriage.exception.ChatUnavailableException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "autotriage.ai", name = "enabled", havingValue = "true", matchIfMissing = true)
class SpringAiChatGateway implements ChatGateway {

    private static final String SYSTEM_INSTRUCTION = """
            You are an SRE assistant.
            Analyze technical information using provided evidence.
            Do not invent production telemetry, incidents, deployments, or system state.
            Clearly distinguish facts from hypotheses.
            """;

    private static final String DEFAULT_CONVERSATION_ID = "default";
    private static final String CHAT_MEMORY_CONVERSATION_ID_KEY = "chat_memory_conversation_id";

    private final ChatClient chatClient;

    public SpringAiChatGateway(
            ObjectProvider<ChatClient.Builder> builderProvider,
            ObjectProvider<ChatMemory> chatMemoryProvider) {
        ChatClient.Builder builder = builderProvider.getIfAvailable();
        if (builder != null) {
            ChatClient.Builder clientBuilder = builder.defaultSystem(SYSTEM_INSTRUCTION);
            ChatMemory chatMemory = chatMemoryProvider.getIfAvailable();
            if (chatMemory != null) {
                clientBuilder.defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build());
            }
            this.chatClient = clientBuilder.build();
        } else {
            this.chatClient = null;
        }
    }

    @Override
    public String answer(String message) {
        return answer(message, DEFAULT_CONVERSATION_ID);
    }

    @Override
    public String answer(String message, String conversationId) {
        if (chatClient == null) {
            throw new ChatUnavailableException("AI chat is not configured for this environment");
        }
        String targetConversationId = (conversationId != null && !conversationId.isBlank())
                ? conversationId
                : DEFAULT_CONVERSATION_ID;

        return chatClient.prompt()
                .advisors(advisorSpec -> advisorSpec.param(CHAT_MEMORY_CONVERSATION_ID_KEY, targetConversationId))
                .user(message)
                .call()
                .content();
    }
}
