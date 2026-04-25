package com.chrisgu.customsrag.ingest;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PdfIngestService {

    private static final int CHUNK_SIZE = 800;
    private static final int OVERLAP = 100;

    private final EmbeddingModel embedder;
    private final JdbcTemplate jdbc;

    private final ApachePdfBoxDocumentParser parser = new ApachePdfBoxDocumentParser();
    private final DocumentSplitter splitter = DocumentSplitters.recursive(CHUNK_SIZE, OVERLAP);

    @Transactional(rollbackFor = Exception.class)
    public IngestResult ingest(String filename) throws Exception {
        Path path = Path.of("pdfs", filename);

        // 1. Parse PDF to text
        Document doc;
        try (var in = new FileInputStream(path.toFile())) {
            doc = parser.parse(in);
        }
        int charCount = doc.text().length();

        // 2. Replace existing doc (idempotent re-ingest)
        jdbc.update("DELETE FROM documents WHERE filename = ?", filename);
        Long documentId = jdbc.queryForObject(
                "INSERT INTO documents (filename, char_count) VALUES (?, ?) RETURNING id",
                Long.class, filename, charCount
        );

        // 3. Split into chunks
        List<TextSegment> segments = splitter.split(doc);
        log.info("Parsed {} → {} chars → {} chunks", filename, charCount, segments.size());

        // 4. Embed + insert each chunk
        for (int i = 0; i < segments.size(); i++) {
            TextSegment seg = segments.get(i);
            Embedding emb = embedder.embed(seg).content();
            jdbc.update(
                    "INSERT INTO chunks (document_id, chunk_index, content, embedding, content_tsv) " +
                            "VALUES (?, ?, ?, ?::vector, to_tsvector('english', ?))",
                    documentId, i, seg.text(), emb.vectorAsList().toString(), seg.text()
            );
        }

        return new IngestResult(filename, documentId, segments.size(), charCount);
    }

    public record IngestResult(String filename, Long documentId, int chunkCount, int charCount) {}
}
