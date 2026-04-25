package com.chrisgu.customsrag.ingest;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/probe")
public class PdfProbeController {

    private final ApachePdfBoxDocumentParser parser = new ApachePdfBoxDocumentParser();

    @GetMapping("/pdf")
    public Map<String, Object> parsePdf(@RequestParam String file) throws Exception {
        Path path = Path.of("pdfs", file);
        try (var in = new FileInputStream(path.toFile())) {
            Document doc = parser.parse(in);
            String text = doc.text();
            return Map.of(
                    "file", file,
                    "charCount", text.length(),
                    "preview", text.substring(0, Math.min(800, text.length())),
                    "tail", text.substring(Math.max(0, text.length() - 300))
            );
        }
    }
}
