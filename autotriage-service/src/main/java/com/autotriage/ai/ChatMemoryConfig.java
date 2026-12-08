package com.autotriage.ai;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Configuration
public class ChatMemoryConfig {

    @Bean
    @ConditionalOnMissingBean(ChatMemory.class)
    public ChatMemory chatMemory() {
        return new InMemoryChatMemory();
    }

    public static class InMemoryChatMemory implements ChatMemory {

        private final Map<String, List<Message>> memories = new ConcurrentHashMap<>();

        @Override
        public void add(String conversationId, List<Message> messages) {
            memories.computeIfAbsent(conversationId, k -> new CopyOnWriteArrayList<>()).addAll(messages);
        }

        @Override
        public List<Message> get(String conversationId) {
            return memories.getOrDefault(conversationId, List.of());
        }

        @Override
        public void clear(String conversationId) {
            memories.remove(conversationId);
        }
    }
}
