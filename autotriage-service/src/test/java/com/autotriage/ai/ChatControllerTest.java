package com.autotriage.ai;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SreAssistantService assistantService;

    @Test
    void chatReturnsAnswer() throws Exception {
        when(assistantService.answer("What can cause latency?", null)).thenReturn("Queueing, slow dependencies, or resource pressure.");

        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What can cause latency?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Queueing, slow dependencies, or resource pressure."));
    }

    @Test
    void chatWithConversationIdReturnsAnswer() throws Exception {
        when(assistantService.answer("Follow up query", "incident-42")).thenReturn("Root cause is disk saturation.");

        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Follow up query\",\"conversationId\":\"incident-42\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Root cause is disk saturation."))
                .andExpect(jsonPath("$.conversationId").value("incident-42"));
    }

    @Test
    void chatRejectsBlankMessage() throws Exception {
        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
