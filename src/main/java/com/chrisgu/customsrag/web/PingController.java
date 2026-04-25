package com.chrisgu.customsrag.web;

import dev.langchain4j.model.chat.ChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
public class PingController {

    private final ChatModel chat;

    public PingController(ChatModel chat) {
        this.chat = chat;
    }

    @GetMapping("/api/ping")
    public String ping(@RequestParam(defaultValue = "Say OK in one word.") String q) {
        log.info("Q: {}", q);
        long start = System.currentTimeMillis();
        String answer = chat.chat(q);
        long elapsedMs = System.currentTimeMillis() - start;
        log.info("A ({} ms): {}", elapsedMs, answer);
        return answer;
    }
}
