package com.autotriage.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

class SreAssistantServiceTest {

    @Test
    void delegatesToChatGateway() {
        ChatGateway gateway = mock(ChatGateway.class);
        when(gateway.answer("evidence", null)).thenReturn("hypothesis with evidence");

        SreAssistantService service = new SreAssistantService(gateway);

        assertThat(service.answer("evidence", null)).isEqualTo("hypothesis with evidence");
    }

    @Test
    void delegatesToChatGatewayWithConversationId() {
        ChatGateway gateway = mock(ChatGateway.class);
        when(gateway.answer("evidence", "conv-1")).thenReturn("hypothesis with evidence");

        SreAssistantService service = new SreAssistantService(gateway);

        assertThat(service.answer("evidence", "conv-1")).isEqualTo("hypothesis with evidence");
    }
}
