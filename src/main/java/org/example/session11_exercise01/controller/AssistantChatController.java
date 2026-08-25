package org.example.session11_exercise01.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RikkeiPay Assistant: endpoint AI assistant (Spring AI + OpenAI).
 * Moi request deu duoc Spring AI Observation tao span "chat <model>"
 * va tu dong export sang Langfuse cung traceId voi HTTP server span.
 */
@RestController
@RequestMapping("/api/assistant")
public class AssistantChatController {

    private static final Logger log = LoggerFactory.getLogger(AssistantChatController.class);

    private final ChatClient chatClient;

    public AssistantChatController(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @GetMapping("/chat")
    public Map<String, Object> chat(@RequestParam(defaultValue = "Xin chao, ban la ai?") String question) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("question", question);
        try {
            String answer = chatClient.prompt()
                    .user(question)
                    .call()
                    .content();
            body.put("answer", answer);
            body.put("status", "OK");
        } catch (Exception ex) {
            log.warn("[RikkeiPay Assistant] Loi goi LLM: {}", ex.getMessage());
            body.put("status", "LLM_UNAVAILABLE");
            body.put("error", ex.getClass().getSimpleName() + ": "
                    + (ex.getMessage() != null ? ex.getMessage() : ""));
        }
        return body;
    }
}
