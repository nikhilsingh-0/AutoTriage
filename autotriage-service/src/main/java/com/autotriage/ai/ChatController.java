package com.autotriage.ai;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
class ChatController {

    private final SreAssistantService assistantService;

    ChatController(SreAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        String answer = assistantService.answer(request.message(), request.conversationId());
        return new ChatResponse(answer, request.conversationId());
    }
}
