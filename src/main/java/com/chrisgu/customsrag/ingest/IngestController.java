package com.chrisgu.customsrag.ingest;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ingest")
@RequiredArgsConstructor
public class IngestController {

    private final PdfIngestService ingestService;

    @PostMapping("/{filename}")
    public PdfIngestService.IngestResult ingest(@PathVariable String filename) throws Exception {
        return ingestService.ingest(filename);
    }
}
