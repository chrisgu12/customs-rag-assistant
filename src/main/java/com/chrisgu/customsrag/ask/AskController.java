package com.chrisgu.customsrag.ask;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/ask")
@RequiredArgsConstructor
public class AskController {

    private final AskService askService;

    @PostMapping
    public AskResponse ask(
            @RequestBody AskRequest request,
            @RequestParam(defaultValue = "hybrid") String mode
    ) {
        return askService.ask(
                request.question(),
                RetrievalMode.valueOf(mode.toUpperCase())
        );
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter askStream(
            @RequestParam("q") String question,
            @RequestParam(defaultValue = "hybrid") String mode
    ) {
        return askService.askStream(
                question,
                RetrievalMode.valueOf(mode.toUpperCase())
        );
    }
}
