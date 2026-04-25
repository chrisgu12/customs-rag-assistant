package com.chrisgu.customsrag.ask;

import java.util.List;

public record AskResponse(
        String answer,
        List<Citation> citations
) {
    public record Citation(
            int index,
            String filename,
            int chunkIndex,
            double similarity,
            String snippet
    ) {}
}
