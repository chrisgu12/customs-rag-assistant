package com.chrisgu.customsrag.ask;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
}
