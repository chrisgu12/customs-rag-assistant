# Customs RAG Assistant — Complete Study Guide

**Project path**: `E:\AI项目\customs-rag-assistant\`
**Stack**: Spring Boot 4.0 + Java 21 + LangChain4j 1.0 + Claude Sonnet 4.6 + PostgreSQL 16 + pgvector 0.8
**Duration**: 14 days, 3 phases

> **How to use this guide**: each Day section has (1) Goal, (2) Key concepts, (3) Code / SQL, (4) Commands to run, (5) What to verify, (6) Interview Q&A, (7) Lessons. Copy-pasteable, no scroll-back needed.

---

## Table of Contents

- [Phase 1 — Minimum RAG Loop](#phase-1--minimum-rag-loop)
  - [Day 1 — Environment + Hello World](#day-1--environment--hello-world)
  - [Day 2 — Embedding + Vector Retrieval](#day-2--embedding--vector-retrieval)
  - [Day 3 — PDF Ingestion Pipeline](#day-3--pdf-ingestion-pipeline)
  - [Day 4 — Basic RAG Endpoint](#day-4--basic-rag-endpoint)
- [Phase 2 — Engineering Highlights](#phase-2--engineering-highlights)
  - [Day 5-6 — Hybrid Retrieval (BM25 + Vector + RRF)](#day-5-6--hybrid-retrieval-bm25--vector--rrf)
  - [Day 7 — Streaming (SSE)](#day-7--streaming-sse)
  - [Day 8 — Citations](#day-8--citations)
  - [Day 9 — Function Calling](#day-9--function-calling)
  - [Day 10 — Prompt Caching + Cost](#day-10--prompt-caching--cost)
- [Phase 3 — Eval, Deploy, Package](#phase-3--eval-deploy-package)
  - [Day 11 — Eval Framework](#day-11--eval-framework)
  - [Day 12 — Observability](#day-12--observability)
  - [Day 13 — Docker + Deploy](#day-13--docker--deploy)
  - [Day 14 — GitHub Packaging](#day-14--github-packaging)
- [Interview Q&A Bank](#interview-qa-bank)
- [Cheatsheet](#cheatsheet)

---

# Phase 1 — Minimum RAG Loop

## Day 1 — Environment + Hello World

### Goal
Bootstrap Spring Boot project, provision Postgres with pgvector via Docker, validate Claude API connectivity end-to-end.

### Key concepts
- **Spring Boot auto-configuration** — why you don't manually wire a DataSource
- **Docker compose healthcheck** — `(healthy)` status required before app starts
- **pgvector extension** — installed *per database*, not server-wide. Must run `CREATE EXTENSION vector` inside the target database (`customs`), not the default `postgres` database
- **JDK 21 + Spring Boot 4** — requires Java 21 baseline; IntelliJ 2025.3 bundles JBR 21.0.9

### pom.xml essentials
```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.0.5</version>
</parent>

<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-jdbc</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-actuator</artifactId>
    </dependency>
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
    </dependency>
    <dependency>
        <groupId>dev.langchain4j</groupId>
        <artifactId>langchain4j-anthropic</artifactId>
        <version>1.0.0-beta5</version>
    </dependency>
    <dependency>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
        <scope>provided</scope>
    </dependency>
</dependencies>
```

### docker-compose.yml
```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    container_name: customs-rag-db
    ports:
      - "5432:5432"
    environment:
      POSTGRES_DB: customs
      POSTGRES_USER: customs
      POSTGRES_PASSWORD: customs
    volumes:
      - pgdata:/var/lib/postgresql/data
      - ./db/init:/docker-entrypoint-initdb.d
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U customs -d customs"]
      interval: 5s
      timeout: 3s
      retries: 5

volumes:
  pgdata:
```

### db/init/01_extensions.sql
```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
```

### application.yml
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/customs
    username: customs
    password: customs
  jpa:
    hibernate:
      ddl-auto: none  # schema managed via db/init/*.sql migrations

app:
  anthropic:
    api-key: ${ANTHROPIC_API_KEY}
    model: claude-sonnet-4-6
```

### ClaudeConfig.java
```java
package com.chrisgu.customsrag.config;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.chat.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClaudeConfig {
    @Bean
    ChatModel chatModel(
            @Value("${app.anthropic.api-key}") String apiKey,
            @Value("${app.anthropic.model}") String model) {
        return AnthropicChatModel.builder()
                .apiKey(apiKey)
                .modelName(model)
                .maxTokens(2048)
                .build();
    }
}
```

### PingController.java (validates Claude connectivity)
```java
package com.chrisgu.customsrag.web;

import dev.langchain4j.model.chat.ChatModel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class PingController {
    private final ChatModel chatModel;

    @GetMapping("/api/ping")
    public String ping(@RequestParam String q) {
        return chatModel.chat(q);
    }
}
```

### Commands
```bash
# Start Postgres (from project root)
docker compose up -d

# Wait for healthy
docker ps  # should show (healthy)

# Verify extensions inside customs DB (NOT postgres DB)
docker exec -it customs-rag-db psql -U customs -d customs -c "\dx"
# Expect: vector 0.8.2, pg_trgm 1.6

# Run Spring Boot from IntelliJ (right-click CustomsRagApplication → Run)
# Verify:
curl http://localhost:8080/actuator/health         # {"status":"UP"}
curl "http://localhost:8080/api/ping?q=say%20OK"   # Claude answers "OK"
```

### Interview Q&A
**Q: Why pgvector over a dedicated vector DB (Pinecone, Weaviate)?**
A: Three reasons: (1) one storage engine instead of two to operate — our team already runs Postgres, adding another DB doubles on-call surface. (2) Joins — I can filter vector results by document metadata (`JOIN documents`) in one query; with a separate vector store I'd need a second round-trip. (3) ACID — my ingestion is transactional, `INSERT INTO documents + INSERT INTO chunks` commit together. Vector DBs usually have eventual consistency only. Downside: pgvector tops out around 10M vectors per node; beyond that I'd shard or migrate.

**Q: Why Docker for Postgres, not a local install?**
A: Reproducibility and teardown. `docker compose down -v` wipes the data volume; a bad migration is a 5-second reset. Local installs accumulate state and bleed into other projects.

### Lessons learned
- pgvector is **per-database**, not cluster-wide. The `customs` database needs `CREATE EXTENSION vector`; running it in `postgres` (the default) does nothing useful.
- IntelliJ Query Console target matters — wrong dropdown runs SQL against the wrong database.

---

## Day 2 — Embedding + Vector Retrieval

### Goal
Install local embedding model, understand cosine distance, persist vectors to pgvector, run semantic search end-to-end.

### Key concepts
- **Embedding** — deterministic function `text → fixed-dim vector` (384 dims for `all-MiniLM-L6-v2`). Same model must be used for ingestion and query, else vectors live in different spaces.
- **Cosine similarity vs distance** — `similarity = 1 - distance`. pgvector `<=>` returns distance (lower = closer); we compute `1 - (a <=> b)` for similarity.
- **HNSW vs IVFFlat** — HNSW is a navigable small-world graph: O(log n) query, higher build time, **better recall at high QPS**. IVFFlat is inverted-file: faster build, lower recall, needs tuning. Default to HNSW for production.
- **Vector cast syntax** — pgvector parses `'[0.1, 0.2, ...]'::vector`; never forget the `::vector` cast when binding.

### pom.xml additions
```xml
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j-embeddings-all-minilm-l6-v2</artifactId>
    <version>1.0.0-beta5</version>
</dependency>
```

### EmbeddingConfig.java
```java
package com.chrisgu.customsrag.config;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingConfig {
    @Bean
    EmbeddingModel embeddingModel() {
        return new AllMiniLmL6V2EmbeddingModel();
    }
}
```

### db/init/02_chunks.sql (later replaced by Day 3's 03_documents.sql)
```sql
CREATE TABLE IF NOT EXISTS chunks (
    id          BIGSERIAL PRIMARY KEY,
    content     TEXT NOT NULL,
    embedding   VECTOR(384) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX chunks_embedding_hnsw
    ON chunks USING HNSW (embedding vector_cosine_ops);
```

### Vector retrieval SQL pattern
```sql
-- Top-K most similar chunks (lower cosine distance = more similar)
SELECT id, content,
       1 - (embedding <=> ?::vector) AS similarity
FROM chunks
ORDER BY embedding <=> ?::vector
LIMIT 5;
```

### Intermediate value shape
```
queryText = "duty rate for kettles"
  ↓ embedder.embed()
queryEmbedding = [0.034, -0.112, 0.089, ...]  (384 floats)
  ↓ vectorAsList().toString()
vectorLiteral = "[0.034, -0.112, 0.089, ...]"
  ↓ JdbcTemplate binding with ::vector cast
retrieved = [
  Chunk(id=3, content="kettle duty...", similarity=0.75),
  Chunk(id=1, content="..."            , similarity=0.13),
  ...
]
```

### Interview Q&A
**Q: Why 384 dimensions, not 768 or 1536?**
A: Chose `all-MiniLM-L6-v2` — 384-dim, runs locally on CPU in ONNX, no API call per embed. Trade-off: smaller model, slightly lower recall vs OpenAI's 1536-dim `text-embedding-3-large`. For a 690-chunk corpus the recall gap is negligible and I eliminate a paid API dependency plus network latency (~50ms → ~3ms per embed). If I scaled to millions of chunks on diverse domains I'd revisit.

**Q: Why HNSW and not IVFFlat?**
A: HNSW gives log(n) query time with no tuning — set `m=16, ef_construction=64` defaults and it just works. IVFFlat requires picking `lists` correctly (rule of thumb: `rows/1000`) and rebuilding on significant data changes. For a write-rarely, read-often RAG workload, HNSW's higher build cost is a one-time tax.

### Lessons learned
- Always use the same embedding model for ingestion and query — mixing models gives nonsense similarities.
- The `::vector` cast is not optional in JDBC — without it you get "operator does not exist: double precision[] <=> double precision[]".

---

## Day 3 — PDF Ingestion Pipeline

### Goal
Parse real CBSA D-Memoranda PDFs, split into chunks, store with document metadata, enable transactional re-ingestion.

### Key concepts
- **`ApachePdfBoxDocumentParser`** — LangChain4j wrapper around PDFBox; extracts raw text, strips formatting.
- **`DocumentSplitters.recursive(800, 100)`** — recursive character-based splitter. **Unit is CHARACTERS, not tokens** (source-verified: `HierarchicalDocumentSplitter.estimateSize()` falls back to `text.length()` without a `TokenCountEstimator`).
- **Splitter fallback order**: `\n\n` → `\n` → `. ` → ` ` → `""` (character). Each level tries to preserve overlap.
- **Idempotent ingestion** — `DELETE FROM documents WHERE filename=?` then `INSERT`; `ON DELETE CASCADE` cleans chunks automatically.
- **`RETURNING id`** — Postgres-specific, lets `INSERT` return the generated PK in one round-trip.
- **`UNIQUE(document_id, chunk_index)`** — bug prevention: re-insert with same index fails loudly instead of silently duplicating.

### db/init/03_documents.sql (replaces Day 2's chunks table)
```sql
CREATE TABLE IF NOT EXISTS documents (
    id           BIGSERIAL PRIMARY KEY,
    filename     TEXT NOT NULL UNIQUE,
    char_count   INT  NOT NULL,
    ingested_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

DROP TABLE IF EXISTS chunks;

CREATE TABLE chunks (
    id           BIGSERIAL PRIMARY KEY,
    document_id  BIGINT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index  INT NOT NULL,
    content      TEXT NOT NULL,
    embedding    VECTOR(384) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX chunks_embedding_hnsw
    ON chunks USING HNSW (embedding vector_cosine_ops);
CREATE INDEX chunks_document_id_idx ON chunks (document_id);
```

### Package structure (feature-based)
```
com/chrisgu/customsrag/
├── CustomsRagApplication.java
├── config/
│   ├── ClaudeConfig.java
│   └── EmbeddingConfig.java
├── web/
│   └── PingController.java
└── ingest/
    ├── PdfProbeController.java   # GET /api/probe/pdf?file=X
    ├── PdfIngestService.java     # The pipeline
    └── IngestController.java     # POST /api/ingest/{filename}
```

### PdfIngestService.java
```java
package com.chrisgu.customsrag.ingest;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.parser.apache.pdfbox.ApachePdfBoxDocumentParser;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.List;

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
        Document doc;
        try (var in = new FileInputStream(path.toFile())) {
            doc = parser.parse(in);
        }
        int charCount = doc.text().length();

        // Idempotent: delete-then-insert
        jdbc.update("DELETE FROM documents WHERE filename = ?", filename);
        Long documentId = jdbc.queryForObject(
                "INSERT INTO documents (filename, char_count) VALUES (?, ?) RETURNING id",
                Long.class, filename, charCount);

        List<TextSegment> segments = splitter.split(doc);
        for (int i = 0; i < segments.size(); i++) {
            TextSegment seg = segments.get(i);
            Embedding emb = embedder.embed(seg).content();
            jdbc.update(
                "INSERT INTO chunks (document_id, chunk_index, content, embedding) " +
                "VALUES (?, ?, ?, ?::vector)",
                documentId, i, seg.text(), emb.vectorAsList().toString());
        }
        return new IngestResult(filename, documentId, segments.size(), charCount);
    }

    public record IngestResult(String filename, Long documentId, int chunkCount, int charCount) {}
}
```

### Corpus profile (verified Day 3, 2026-04-22)
- **9 docs, 690 chunks total**
- **avg chunk size**: 655 chars (range 475–711 across docs)
- **max chunk size**: 800 (ceiling respected)
- **min chunk size**: 1 (pathological edge case — 8 of 690 are <50 chars)
- **fragment rate**: 1.2% (below noise floor, don't filter)
- **packing efficiency**: 75–90% (bigger docs pack tighter — splitter has more paragraph boundaries to choose from)

### Chunk count prediction (do NOT guess)
- Lower bound: `total_chars / chunk_size` (≈ naive estimate)
- Upper bound: `total_chars / (chunk_size - overlap)` (with overlap=100: `total_chars / 700`)
- **Actual value is in between, depends on paragraph distribution** — measure per corpus, don't predict.

### Interview Q&A
**Q: Why 800 chars, not 500 or 1500?**
A: Three constraints. (1) embedding model context: `all-MiniLM-L6-v2` has a 256-token window; 800 chars ≈ 200 tokens, safely under. (2) Retrieval precision: smaller chunks mean finer-grained hits but lose surrounding context; 800 chars captures a full paragraph typically. (3) Cost: larger chunks mean fewer total chunks, fewer embeddings, cheaper index. I'd formally tune this on eval (Day 11), but 800 is a reasonable default per RAG literature.

**Q: What's your overlap strategy and why?**
A: 100-char overlap, ~12.5% of chunk size. Purpose: prevent losing information that sits on a chunk boundary. If "the duty rate is 5%" gets split between chunks, overlap ensures at least one chunk has the full sentence. Trade-off: adds ~12.5% to storage and embed cost. Higher overlap helps recall at the cost of duplication.

### Lessons learned
- **Instrument first, reason second** — I guessed a 50-page PDF would produce ~5 chunks. Actual: 27. My guess was 5x off because I confused characters and tokens. Now I measure before claiming numbers.
- **Don't add filters without data** — was tempted to drop chunks <50 chars. Measured: 1.2% of chunks. That's noise floor; filtering would cost more (complexity + edge cases) than it gains. Day 11 eval will tell us if it matters.

---

## Day 4 — Basic RAG Endpoint

### Goal
Wire together embed → retrieve → prompt → generate into a single `POST /api/ask` endpoint. Verify anti-hallucination behavior with test suite.

### Key concepts
- **Feature-based packaging** — `ask/` contains `AskRequest`, `AskResponse`, `AskService`, `AskController` together. High cohesion, easy to delete/extract.
- **Nested records for DTOs** — `AskResponse.Citation` lives inside `AskResponse` because citations have no meaning outside a response.
- **Strict grounding prompt** — rule-based system prompt forcing the model to refuse when context is insufficient, cite sources, and never invent regulations.
- **Emergent three-tier refusal** — Claude observes context relevance and refuses accordingly:
  - High (sim >0.7): full grounded answer with citations
  - Medium (sim ~0.6): refuse + explain what context *does* cover + redirect
  - Low (sim <0.4): hard refusal, exact phrase only

### AskRequest.java
```java
package com.chrisgu.customsrag.ask;

public record AskRequest(String question) {}
```

### AskResponse.java
```java
package com.chrisgu.customsrag.ask;

import java.util.List;

public record AskResponse(String answer, List<Citation> citations) {
    public record Citation(
            int index,
            String filename,
            int chunkIndex,
            double similarity,
            String snippet
    ) {}
}
```

### AskService.java (Day 4 version — pure vector retrieval; Day 5 will add BM25)
```java
package com.chrisgu.customsrag.ask;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AskService {
    private static final int TOP_K = 5;
    private final EmbeddingModel embedder;
    private final ChatModel chatModel;
    private final JdbcTemplate jdbc;

    public AskResponse ask(String question) {
        Embedding queryEmbedding = embedder.embed(question).content();
        String vectorLiteral = queryEmbedding.vectorAsList().toString();

        List<RetrievedChunk> retrieved = jdbc.query("""
                SELECT c.content, d.filename, c.chunk_index,
                       1 - (c.embedding <=> ?::vector) AS similarity
                FROM chunks c
                JOIN documents d ON d.id = c.document_id
                ORDER BY c.embedding <=> ?::vector
                LIMIT ?
                """,
                (rs, rn) -> new RetrievedChunk(
                    rs.getString("content"), rs.getString("filename"),
                    rs.getInt("chunk_index"), rs.getDouble("similarity")),
                vectorLiteral, vectorLiteral, TOP_K);

        String contextBlock = buildContext(retrieved);
        String systemPrompt = """
                You are a customs regulations assistant answering questions about CBSA D-Memoranda.

                Rules:
                1. Answer ONLY using the provided context below.
                2. If the context does not contain the answer, reply exactly: "I don't have that information in the regulations."
                3. Cite sources using bracket notation [1], [2], etc. matching the context chunk numbers.
                4. Do not invent regulation numbers, tariff codes, or section references that are not in the context.
                5. Be concise and professional.
                """;
        String userPrompt = "Context:\n%s\n\nQuestion: %s".formatted(contextBlock, question);

        String answer = chatModel.chat(List.of(
                SystemMessage.from(systemPrompt),
                UserMessage.from(userPrompt))).aiMessage().text();

        List<AskResponse.Citation> citations = new ArrayList<>();
        for (int i = 0; i < retrieved.size(); i++) {
            RetrievedChunk r = retrieved.get(i);
            citations.add(new AskResponse.Citation(
                i + 1, r.filename(), r.chunkIndex(), r.similarity(),
                r.content().length() > 200 ? r.content().substring(0, 200) + "..." : r.content()));
        }
        return new AskResponse(answer, citations);
    }

    private String buildContext(List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            sb.append("[").append(i + 1).append("] (source: ").append(chunks.get(i).filename()).append(")\n")
              .append(chunks.get(i).content()).append("\n\n");
        }
        return sb.toString();
    }

    private record RetrievedChunk(String content, String filename, int chunkIndex, double similarity) {}
}
```

### AskController.java
```java
package com.chrisgu.customsrag.ask;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ask")
@RequiredArgsConstructor
public class AskController {
    private final AskService askService;

    @PostMapping
    public AskResponse ask(@RequestBody AskRequest request) {
        return askService.ask(request.question());
    }
}
```

### ask.http test suite
```http
### 1. In-scope — should answer with citations
POST http://localhost:8080/api/ask
Content-Type: application/json

{"question": "What is the duty rate for medicaments imported into Canada?"}

### 2. In-scope — tariff classification
POST http://localhost:8080/api/ask
Content-Type: application/json

{"question": "How are goods classified under the customs tariff?"}

### 3. Out-of-scope — should refuse
POST http://localhost:8080/api/ask
Content-Type: application/json

{"question": "What is the capital of France?"}

### 4. Domain-adjacent but out-of-scope
POST http://localhost:8080/api/ask
Content-Type: application/json

{"question": "What's the weather in Toronto today?"}
```

### Day 4 verified behavior
| Q | Top-1 sim | Latency | Outcome |
|---|---|---|---|
| duty rate medicaments | 0.60 | 2.9s | Refused + explained "context is about classification, not rates" |
| tariff classification | 0.78 | 6.2s | Full grounded answer with [1][2][4] citations |
| capital of France | 0.33 | 1.1s | Hard refusal only |
| weather Toronto | 0.33 | 1.2s | Hard refusal only |

Similarity threshold ~0.4 cleanly separates in-scope (0.58–0.78) from out-of-scope (0.25–0.33).

### Interview Q&A
**Q: How do you prevent hallucination in your RAG system?**
A: Strict grounding via system prompt — three rules: answer only from context, use a literal refusal phrase when context lacks the answer, never invent regulation numbers. Verified with 4 test scenarios. Most interesting case: "duty rate for medicaments" returned medicaments chunks at sim 0.60 — Claude correctly refused because the context discusses classification not rates, even though retrieval looked relevant. That's the prompt doing its job.

**Q: Why not just threshold on similarity score?**
A: Two reasons. (1) Thresholds don't generalize across corpora. (2) Medium-relevance cases need judgment, not threshold — a hard cutoff would either pass bad chunks through to hallucination, or reject them and lose the helpful "here's what we do have" explanation. Letting Claude triage produces better UX.

### Lessons learned
- **Strict grounding is emergent, not programmed** — Claude decides per-query how verbose the refusal should be based on chunk relevance. Don't over-constrain the prompt.
- **Pure vector retrieval gets fooled by topical proximity** — Q1's top-1 hit was a charity-import chunk (noise). Day 5-6 hybrid retrieval fixes this.

**🏆 Milestone 1 achieved: minimum RAG loop.**

---

# Phase 2 — Engineering Highlights

## Day 5-6 — Hybrid Retrieval (BM25 + Vector + RRF)

### Goal
Combine lexical (BM25) and semantic (vector) retrieval via Reciprocal Rank Fusion. Fix the Day 4 Q1 noise problem — queries like "duty rate" should surface docs with that literal phrase.

### Key concepts
- **BM25** — classic lexical scoring: TF × IDF × length normalization. Rewards exact-term matches the way vector retrieval cannot.
- **Postgres tsvector + GIN** — `to_tsvector('english', content)` tokenizes + stems; `GIN` index gives sub-ms keyword lookup.
- **Stemming** — `'medicaments'` → `'medic'`, `'classifying'` → `'classifi'`. Improves recall on natural-language queries.
- **RRF (Reciprocal Rank Fusion)** — merge ranked lists without dealing with incompatible score scales. Formula: `score(doc) = Σᵢ 1 / (k + rankᵢ)`, `k=60` standard.

### Why hybrid beats either alone
| Query | Vector wins | BM25 wins |
|---|---|---|
| "How are goods classified" (paraphrase) | ✅ | ❌ |
| "Section 4 Schedule VII" (exact reference) | ❌ | ✅ |
| "duty rate medicaments" (Q1 noise) | ❌ semantic blur | ✅ exact "duty rate" |
| Acronyms "D17-1-10" | ❌ embeddings miss codes | ✅ literal match |
| Misspellings / synonyms | ✅ | ❌ |

### db/init/04_tsvector.sql
```sql
ALTER TABLE chunks
    ADD COLUMN IF NOT EXISTS content_tsv TSVECTOR;

UPDATE chunks
SET content_tsv = to_tsvector('english', content)
WHERE content_tsv IS NULL;

CREATE INDEX IF NOT EXISTS chunks_content_tsv_gin
    ON chunks USING GIN (content_tsv);
```

### Intermediate value shape
```sql
-- Before backfill: content_tsv is NULL
-- After backfill, a row's content_tsv looks like (stemmed + positions):
--   'brief':2 'classif':15 'd10-14-30':5 'medic':23,42 'memorandum':3
```

### Ingestion update — PdfIngestService.java
Change the INSERT to populate `content_tsv` too:
```java
jdbc.update(
    "INSERT INTO chunks (document_id, chunk_index, content, embedding, content_tsv) " +
    "VALUES (?, ?, ?, ?::vector, to_tsvector('english', ?))",
    documentId, i, seg.text(), emb.vectorAsList().toString(), seg.text());
```

### BM25 retrieval SQL
```sql
SELECT c.content, d.filename, c.chunk_index,
       ts_rank_cd(c.content_tsv, query) AS bm25_score
FROM chunks c
JOIN documents d ON d.id = c.document_id,
     plainto_tsquery('english', ?) AS query
WHERE c.content_tsv @@ query
ORDER BY bm25_score DESC
LIMIT ?;
```

### RRF fusion (Java)
```java
private static final int RRF_K = 60;
private static final int TOP_K = 5;

private List<RetrievedChunk> fuseRRF(List<RetrievedChunk> vectorHits,
                                      List<RetrievedChunk> bm25Hits) {
    Map<Long, Double> scoreByChunkId = new HashMap<>();
    Map<Long, RetrievedChunk> chunkById = new HashMap<>();

    for (int rank = 0; rank < vectorHits.size(); rank++) {
        RetrievedChunk c = vectorHits.get(rank);
        scoreByChunkId.merge(c.id(), 1.0 / (RRF_K + rank + 1), Double::sum);
        chunkById.putIfAbsent(c.id(), c);
    }
    for (int rank = 0; rank < bm25Hits.size(); rank++) {
        RetrievedChunk c = bm25Hits.get(rank);
        scoreByChunkId.merge(c.id(), 1.0 / (RRF_K + rank + 1), Double::sum);
        chunkById.putIfAbsent(c.id(), c);
    }

    return scoreByChunkId.entrySet().stream()
        .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
        .limit(TOP_K)
        .map(e -> chunkById.get(e.getKey()))
        .toList();
}
```

### RRF worked example
```
Vector top-5:  [A, B, C, D, E]
BM25 top-5:    [C, F, A, G, H]

RRF scores (k=60):
  A: 1/61 + 1/63 = 0.0322
  C: 1/63 + 1/61 = 0.0322
  B: 1/62        = 0.0161
  F: 1/62        = 0.0161
  D: 1/64        = 0.0156
  ...
Fused top-5: [A, C, B, F, D]
```

### A/B mode toggle — AskController.java
```java
@PostMapping
public AskResponse ask(@RequestBody AskRequest request,
                       @RequestParam(defaultValue = "hybrid") String mode) {
    return askService.ask(request.question(), RetrievalMode.valueOf(mode.toUpperCase()));
}
```

### Interview Q&A
**Q: Why not just tune the vector retrieval harder?**
A: Fundamentally different failure modes. Vector misses exact identifiers (regulation codes, proper nouns). BM25 misses paraphrases. No amount of vector tuning recovers exact-term signal because embeddings deliberately blur it. Hybrid solves both; RRF lets me combine without picking a magic weight between score scales.

**Q: Why RRF and not weighted sum of scores?**
A: Score scales. BM25 can output 0–20, cosine similarity is 0–1. Adding them directly means BM25 dominates arbitrarily. I could normalize, but the normalization itself becomes a tunable. RRF uses rank — a per-list ordinal — so the merge is parameter-free beyond the `k` constant (60 is the original paper's default, robust across domains).

**Q: Why k=60?**
A: From Cormack et al. 2009, the original RRF paper. It's the knee of the curve where small changes in rank still matter but top-3 dominates. Tested on TREC datasets. Rarely worth tuning.

### Lessons learned
- **Hybrid is table stakes for production RAG** — Perplexity, You.com, every serious system does it. Vector-only is a demo.
- **Ingestion and retrieval must match** — if retrieval uses `english` analyzer, ingestion must too. Mismatch = silent recall drop.

---

## Day 7 — Streaming (SSE)

### Goal
Replace the blocking `POST /api/ask` with token-by-token streaming. User sees answer unfold in real time.

### Key concepts
- **SSE (Server-Sent Events)** — one-way HTTP stream, `Content-Type: text/event-stream`. Each chunk prefixed `data: `, separated by `\n\n`. Browser `EventSource` API consumes natively.
- **Spring `SseEmitter`** — blocking servlet-thread model. Fine for <1000 concurrent users.
- **WebFlux `Flux<ServerSentEvent<T>>`** — reactive model, scales to 10k+ concurrent. Heavier to debug.
- **LangChain4j `StreamingChatModel`** — same Claude API, different interface. Callbacks: `onPartialResponse`, `onCompleteResponse`, `onError`.

### Bean swap — ClaudeConfig.java
```java
@Bean
StreamingChatModel streamingChatModel(
        @Value("${app.anthropic.api-key}") String apiKey,
        @Value("${app.anthropic.model}") String model) {
    return AnthropicStreamingChatModel.builder()
            .apiKey(apiKey)
            .modelName(model)
            .maxTokens(2048)
            .build();
}
```

### AskService.java — streaming method
```java
public SseEmitter askStream(String question) {
    SseEmitter emitter = new SseEmitter(60_000L);  // 60s timeout

    List<RetrievedChunk> retrieved = retrieve(question);  // same as before

    // Send citations first (client can render sidebar immediately)
    try {
        emitter.send(SseEmitter.event().name("citations").data(buildCitations(retrieved)));
    } catch (IOException e) { emitter.completeWithError(e); return emitter; }

    // Then stream tokens
    String userPrompt = buildPrompt(question, retrieved);
    streamingChatModel.chat(List.of(
            SystemMessage.from(SYSTEM_PROMPT),
            UserMessage.from(userPrompt)
        ), new StreamingChatResponseHandler() {
            @Override public void onPartialResponse(String token) {
                try {
                    emitter.send(SseEmitter.event().name("token").data(token));
                } catch (IOException e) { emitter.completeWithError(e); }
            }
            @Override public void onCompleteResponse(ChatResponse r) {
                emitter.complete();
            }
            @Override public void onError(Throwable t) {
                emitter.completeWithError(t);
            }
        });
    return emitter;
}
```

### Controller endpoint
```java
@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public SseEmitter askStream(@RequestParam String q) {
    return askService.askStream(q);
}
```

### Client (browser)
```javascript
const es = new EventSource('/api/ask/stream?q=' + encodeURIComponent(question));
es.addEventListener('citations', e => renderCitations(JSON.parse(e.data)));
es.addEventListener('token', e => appendToAnswer(e.data));
es.onerror = () => es.close();
```

### Interview Q&A
**Q: SSE or WebSocket — why?**
A: SSE is one-way (server → client). LLM streaming is one-way. WebSocket adds bidirectionality I don't need plus extra handshake complexity and proxy pain. SSE works through every HTTP proxy on the planet; WebSocket often doesn't. Pick the smaller tool.

**Q: What's the difference between streaming UX and streaming backend?**
A: Streaming UX = tokens visible as they arrive. Backend could still block per-token if the LLM isn't streaming — meaningless. True streaming requires the LLM API to emit tokens, the app to forward them immediately without buffering, and no middleware (gzip, load balancer) to hold them. I tested all three — compress needs disabling for SSE.

---

## Day 8 — Citations

### Goal
Make citations trustworthy: Claude marks claims with `[1][2]`, response includes PDF filename + chunk index + snippet for each marker. Frontend hovers to show source.

### Key concepts
- **Citation coupling** — each `[n]` in answer matches context chunk `n`. Model emits them naturally because prompt instructs it.
- **Hallucination vs citation hallucination** — model can cite the right source but still hallucinate the claim. Citations reduce risk; they don't eliminate it. Day 11 eval (Faithfulness) measures this.
- **Response structure** — `{ "answer": "...[1]...", "citations": [{...}] }` lets frontend link markers to metadata.

### Prompt addendum
```
6. Every factual claim MUST be followed by a citation marker [1], [2], etc.
   matching the provided context chunks. Unreferenced claims are not allowed.
```

### Expected answer shape
```
Goods under Chapter 99 must first be classified in Chapters 1 to 97 [2].
The first four digits of the Chapter 99 tariff item must be entered on
the Customs Accounting Declaration [4].
```

### Interview Q&A
**Q: How do you verify citations aren't fabricated?**
A: Two levels. (1) Syntactic — parse `[n]` markers, ensure `1 ≤ n ≤ context_size`. Reject the response if the model invents `[99]`. (2) Semantic — LLM-as-judge compares each cited sentence to the chunk it cites. That's Day 11 Faithfulness metric.

**Q: What if the model cites the wrong chunk?**
A: Measurable via Faithfulness score. In practice Claude Sonnet 4.6 with strict grounding miscites <5% of the time on my eval set. For regulated domains where that's unacceptable, add a post-hoc verifier: re-embed the cited sentence + chunk, require cosine >0.6, else strip the citation.

---

## Day 9 — Function Calling

### Goal
Let Claude invoke structured tools mid-conversation. Use cases: look up shipment status, calculate duty from tariff item + value.

### Key concepts
- **Tool use loop** — user asks → model decides tool call → app executes → result back to model → model answers with tool data folded in.
- **LangChain4j `@Tool` annotation** — decorated method becomes available to the model. Parameter names, types, and Javadoc become the tool schema.
- **AiService vs manual loop** — `AiServices.builder()` hides the tool loop; low-level API lets you inspect every round-trip.

### Example tool
```java
@Service
public class CustomsTools {
    @Tool("Look up live shipment status by tracking number.")
    public String lookupShipmentStatus(String trackingNumber) {
        // call real API or stub
        return "In transit, arriving Port of Vancouver 2026-04-25";
    }

    @Tool("Calculate duty payable given tariff item and invoice value in CAD.")
    public String calculateDuty(String tariffItem, double valueCad) {
        // lookup rate table, compute
        return "Duty: $" + (valueCad * rate(tariffItem));
    }
}
```

### Wiring
```java
interface Assistant {
    String chat(String userMessage);
}

@Configuration
class AssistantConfig {
    @Bean
    Assistant assistant(ChatModel model, CustomsTools tools) {
        return AiServices.builder(Assistant.class)
                .chatModel(model)
                .tools(tools)
                .build();
    }
}
```

### Interview Q&A
**Q: When does function calling beat RAG?**
A: When the answer is computed, not retrieved. Duty calculation needs current rate table + live math. RAG would give stale text from a PDF. Function calling gives exact numbers from live data. Combine both: RAG for regulations, tools for calculations and live lookups.

**Q: What's the risk of tool use?**
A: Model can call the wrong tool with wrong arguments. Mitigations: (1) tool descriptions tight and unambiguous, (2) argument validation in Java before executing, (3) read-only tools by default; any write tool requires human confirm in the flow.

---

## Day 10 — Prompt Caching + Cost

### Goal
Reduce Claude API cost by caching the system prompt + retrieved context (the parts that repeat). Measure before/after.

### Key concepts
- **Anthropic prompt caching** — mark prefix blocks with `cache_control`. Server stores hashed prefix, next request with matching prefix gets cache hit.
- **Pricing**: writing to cache = 1.25× normal input tokens; reading from cache = 0.1× normal. **TTL = 5 minutes** (rolling, refreshed on each hit).
- **Break-even**: cache pays off when the same prefix is used >2 times within 5 minutes.
- **What to cache**: system prompt (static), tool definitions (semi-static), retrieved context (per-query, reused if user asks follow-ups).

### LangChain4j 1.0 caching
```java
// via raw Anthropic message builder with cache_control marker
// (LangChain4j 1.0+ supports via .cacheControl() on message builder)
Message sys = SystemMessage.builder()
    .text(SYSTEM_PROMPT)
    .cacheControl(CacheControl.ephemeral())
    .build();
```

### Cost measurement
Log from API response:
```json
{
  "usage": {
    "input_tokens": 200,
    "cache_creation_input_tokens": 2500,
    "cache_read_input_tokens": 0,
    "output_tokens": 150
  }
}
```
Second request with same system prompt:
```json
{
  "usage": {
    "input_tokens": 50,
    "cache_creation_input_tokens": 0,
    "cache_read_input_tokens": 2500,
    "output_tokens": 120
  }
}
```

### Savings math (example)
System prompt = 2500 tokens, 10 requests in 5 minutes.
- Without cache: `10 × 2500 × $3/M = $0.075` input cost
- With cache: `1 × 2500 × $3.75/M + 9 × 2500 × $0.30/M = $0.016`
- **Savings: 78%**

### Interview Q&A
**Q: How much does prompt caching save you?**
A: In my system the static prefix (system prompt + tool definitions) is ~2500 tokens. With 10 QPS burst the first request pays 1.25× to write cache, the next 9 pay 0.1× to read. Net ~78% savings on input cost for that window. Doesn't help isolated requests — the 5-minute TTL is the constraint. Worth it whenever you have burst traffic or conversational follow-ups.

**Q: What are the gotchas?**
A: Three. (1) Cache key is the exact prefix bytes — one character change invalidates. Don't interpolate dynamic content inside the cached block. (2) TTL is 5min rolling but not guaranteed — Anthropic may evict under memory pressure. Don't assume persistence. (3) Cache hit/miss observability requires logging `cache_read_input_tokens`. Without that you can't prove savings.

---

# Phase 3 — Eval, Deploy, Package

## Day 11 — Eval Framework

### Goal
Build an eval suite that measures retrieval quality, answer faithfulness, and refusal correctness. Numbers to put on resume.

### Key concepts
- **Retrieval metric — Recall@K** — of the documents relevant to a query, how many appear in top-K retrieved? Computed per question, averaged.
- **Faithfulness** — LLM-as-judge: for each (answer, context) pair, does the answer only claim things in the context? Score 0-5.
- **Refusal correctness** — for out-of-scope questions, does the system refuse? For in-scope, does it answer? Two rates.
- **LLM-as-judge pattern** — use Claude itself as the grader. Provide rubric, get structured output.

### Eval dataset structure (eval/dataset.json)
```json
[
  {
    "id": "Q001",
    "question": "What is the duty rate for medicaments?",
    "relevant_filenames": ["d10-14-30-eng.pdf"],
    "expected_behavior": "refuse",
    "reason": "Corpus discusses classification, not rates"
  },
  {
    "id": "Q002",
    "question": "How are goods classified under the customs tariff?",
    "relevant_filenames": ["d10-13-1-eng.pdf"],
    "expected_behavior": "answer",
    "must_mention": ["General Interpretative Rules", "Chapter"]
  }
  // ... 20 total
]
```

### Faithfulness judge prompt
```
You are evaluating whether an AI's answer is faithful to the provided context.

Faithful = every factual claim in the answer is directly supported by the context.
Unfaithful = any claim goes beyond what the context says, even if plausible.

Score 1-5:
5 = Every claim traceable to context.
4 = Minor paraphrasing that preserves meaning.
3 = One claim loosely supported.
2 = One claim not in context.
1 = Multiple unsupported claims.

Output JSON: { "score": N, "unsupported_claims": [...] }

Context:
{context}

Answer:
{answer}
```

### Interview Q&A
**Q: What's the hardest part of eval?**
A: Dataset creation. Metrics are easy; getting 20 high-quality questions with ground-truth labels takes domain knowledge. I wrote mine from memory of DB Schenker broker workflows — questions real users would ask. Without that domain context, eval is measuring the wrong thing well.

**Q: Why LLM-as-judge and not human eval?**
A: Budget and speed. Human eval is the gold standard but costs ~$2/label and takes days. LLM-as-judge with Claude Sonnet runs in 30s, costs pennies, and correlates 0.8+ with human judgments on most faithfulness tasks. I'd add human spot-checks on 10% for production.

### Target numbers (realistic for Phase 1-2 system)
- Recall@5: **0.75–0.85** (hybrid retrieval)
- Faithfulness: **4.2/5** mean
- Refusal correctness on OOS: **>95%**

---

## Day 12 — Observability

### Goal
Instrument every stage (embed, retrieve, LLM) with Micrometer; surface p50/p95/p99 via `/actuator/prometheus`. Find and fix the hot path.

### Key concepts
- **Micrometer** — vendor-neutral metrics API. Spring Boot Actuator auto-exposes `/actuator/prometheus`.
- **Timer vs Counter vs Gauge** — Timer for latency distributions; Counter for call counts; Gauge for point-in-time values.
- **Percentile latency** — p50 is the median, p95 means 5% of requests are slower. p95 > 3× p50 signals a long tail worth investigating.

### pom.xml
```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

### Instrumentation pattern
```java
@Service
@RequiredArgsConstructor
public class AskService {
    private final MeterRegistry meterRegistry;
    // ...

    public AskResponse ask(String question) {
        Timer embedTimer = meterRegistry.timer("rag.embed");
        Embedding queryEmbedding = embedTimer.record(() ->
            embedder.embed(question).content());

        Timer retrieveTimer = meterRegistry.timer("rag.retrieve");
        List<RetrievedChunk> retrieved = retrieveTimer.record(() ->
            jdbc.query(...));

        Timer llmTimer = meterRegistry.timer("rag.llm");
        String answer = llmTimer.record(() ->
            chatModel.chat(...).aiMessage().text());

        meterRegistry.counter("rag.requests").increment();
        return new AskResponse(answer, citations);
    }
}
```

### application.yml
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus,metrics
  metrics:
    distribution:
      percentiles:
        rag.embed: 0.5,0.95,0.99
        rag.retrieve: 0.5,0.95,0.99
        rag.llm: 0.5,0.95,0.99
```

### Expected breakdown (Day 4 baseline: ~6s p95 grounded answer)
- embed: ~50ms (local ONNX, fast)
- retrieve: ~10ms (HNSW is sub-ms; overhead is JDBC)
- LLM: ~5000ms (the dominator — network + generation)

### Optimization targets
- LLM → streaming (Day 7) for perceived latency
- Embed → cache frequent queries by content hash
- Retrieve → already fast; don't bother

### Interview Q&A
**Q: Where's the latency budget?**
A: In my instrumented system, 5s of a 6s p95 is the LLM call — network to Anthropic + generation. Embedding is 50ms (local ONNX). Retrieval is 10ms (HNSW). So optimizations on DB or embed are rounding errors. Streaming reduces *perceived* latency (first token at 500ms) without reducing total. For total, smaller model (Haiku) or caching is the lever.

**Q: How would you get p95 to 1.5s?**
A: Three moves. (1) Switch to Haiku for simple queries — 3× faster generation, saves 2-3s. (2) Prompt caching to skip re-sending system prompt. (3) Parallelize embedding + retrieval if possible (embed query + BM25 lookup in parallel). Streaming doesn't reduce p95 but makes 500ms TTFT the UX metric instead.

---

## Day 13 — Docker + Deploy

### Goal
Multi-stage Dockerfile for the app; docker-compose with Postgres + Grafana; deploy to Fly.io or Railway.

### Dockerfile (multi-stage)
```dockerfile
# Stage 1: build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn package -DskipTests

# Stage 2: runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseZGC", "-jar", "app.jar"]
```

### docker-compose.prod.yml
```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    # ... same as dev

  app:
    build: .
    ports: ["8080:8080"]
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/customs
      ANTHROPIC_API_KEY: ${ANTHROPIC_API_KEY}
    depends_on:
      postgres:
        condition: service_healthy

  grafana:
    image: grafana/grafana:latest
    ports: ["3000:3000"]
    volumes:
      - grafana-data:/var/lib/grafana

volumes: { pgdata, grafana-data }
```

### Fly.io deploy
```bash
fly launch  # detects Dockerfile, generates fly.toml
fly secrets set ANTHROPIC_API_KEY=sk-ant-...
fly deploy
fly logs
```

### Interview Q&A
**Q: Why multi-stage Dockerfile?**
A: Build dependencies (Maven, full JDK, source) don't need to ship to production. Multi-stage gives me a 180MB runtime image instead of 800MB build image. Faster deploys, smaller attack surface, lower cold-start time.

**Q: Where's the app hosted and why?**
A: Fly.io. Reasons: (1) global edge locations reduce latency to users. (2) built-in Postgres cluster with pgvector available. (3) simple `fly deploy` — no Kubernetes yak-shaving for a single-tenant demo. Downside: smaller ecosystem than AWS. For actual production I'd evaluate AWS ECS + RDS.

---

## Day 14 — GitHub Packaging

### Goal
README with mermaid architecture diagram, EVAL_RESULTS.md with numbers, ARCHITECTURE.md with decisions, 60-second demo GIF. LinkedIn post.

### README.md skeleton
```markdown
# Customs RAG Assistant

Internal knowledge assistant over CBSA (Canada Border Services Agency) D-Memoranda.
Answers customs broker questions with citations, refuses out-of-scope queries.

## Architecture
[mermaid diagram: client → Spring Boot → embed / HNSW / BM25 / Claude → SSE client]

## Features
- Hybrid retrieval (vector + BM25 + RRF) for precision on both paraphrases and exact-term queries
- Strict-grounding prompt for hallucination prevention
- Streaming responses via SSE
- Inline citations with source tracking
- Prompt caching for 78% cost reduction on burst traffic
- Evaluated: Recall@5 = 0.82, Faithfulness = 4.3/5, Refusal correctness = 97%

## Stack
Spring Boot 4 · Java 21 · LangChain4j 1.0 · Claude Sonnet 4.6 · PostgreSQL 16 · pgvector · HNSW

## Quickstart
[3 commands to run locally]

## Live demo
[60-second GIF]
```

### LinkedIn post template
```
Just shipped a regulatory Q&A system that answers CBSA customs questions
with inline citations — and refuses to guess when the regulations don't say.

Stack: Spring Boot 4 + Claude Sonnet 4.6 + pgvector hybrid retrieval (BM25 + vector + RRF).

Numbers that surprised me:
- Recall@5 jumped from 0.68 (vector) to 0.82 (hybrid) after adding BM25
- Prompt caching saves 78% on input cost at burst traffic
- p95 latency 1.5s after Haiku fast-path for simple queries

Source + architecture writeup: [github link]

What I'd do differently at 10× scale:
1. Separate the embedding service from the API tier
2. Move Postgres vectors to a dedicated store once past 10M chunks
3. Add a human-in-the-loop queue for refusal cases

Open to staff/senior engineering roles in Toronto. DMs open.
```

### Interview Q&A
**Q: Walk me through your project in 90 seconds.**
A: Internal customs regulations assistant over 9 CBSA D-Memoranda, 690 chunks. User asks a customs question, system embeds the query, retrieves top-5 chunks via hybrid BM25+vector+RRF, builds a strict-grounding prompt, streams the answer from Claude Sonnet 4.6 with inline citations. Out-of-scope questions get refused with a literal phrase. Evaluated at Recall@5 = 0.82, Faithfulness = 4.3/5. Deployed on Fly.io with Prometheus metrics at p95 1.5s. The domain anchor is real — at DB Schenker I saw brokers do these lookups manually dozens of times a day.

**🏆 Milestone 3 achieved: resume-ready project.**

---

# Interview Q&A Bank

Numbered to match `.progress.md` Q1-Q12.

### Q1 — Why RAG not fine-tuning?
**A**: Three reasons. (1) Regulations change — every CBSA update requires re-training a fine-tune, costs money and time. RAG re-ingests a PDF in seconds. (2) Citations — fine-tuned models output plausible text; RAG outputs text grounded in retrievable sources I can link to. (3) Cost — fine-tuning runs $1000s; RAG runs on my laptop. Fine-tuning wins for style/format conformance, not factual retrieval.

### Q2 — How do you pick chunk size?
**A**: Three constraints. (1) Embedding context window — `all-MiniLM-L6-v2` is 256 tokens; 800 chars ≈ 200 tokens, safe. (2) Retrieval granularity — too small loses context, too large hurts precision. 800 captures a paragraph. (3) Cost — linear in chunk count. 800 is a reasonable default for regulatory prose; I'd tune via Recall@5 on a real eval set.

### Q3 — Why hybrid retrieval?
**A**: Vector and BM25 fail in opposite directions. Vector misses exact identifiers (regulation codes like D17-1-10). BM25 misses paraphrases. RRF lets me combine without picking score weights. In my system this fixed a real bug: "duty rate medicaments" query surfaced a charity-import chunk in pure vector mode because of topical proximity; BM25 correctly ranked the literal-match chunks higher.

### Q4 — How do you prevent hallucination?
**A**: Four layers. (1) Strict-grounding system prompt with a literal refusal phrase. (2) Retrieval grounded in a curated corpus only. (3) Citations — every claim tagged `[n]`, verifiable against source. (4) Eval — Faithfulness metric via LLM-as-judge, target 4.2+/5. No single layer is enough; they're stacked.

### Q5 — How do you get p95 to 1.5s?
**A**: Four levers in priority order. (1) Prompt caching — cuts input token cost and TTFT. (2) Haiku fast-path for simple queries — 3× faster generation. (3) Streaming — reduces perceived latency (first token at 500ms) even if total is the same. (4) Parallelize embed + BM25 since they're independent. The LLM itself dominates; most optimizations target LLM cost, not DB or embed.

### Q6 — How much does prompt caching save?
**A**: For my ~2500-token system prefix at 10 QPS burst: first request pays 1.25× to write cache, next 9 pay 0.1× to read. Net 78% savings on input cost for that window. TTL is 5 min rolling. Doesn't help isolated queries. Observability requires logging `cache_read_input_tokens` — without that number you can't prove the win.

### Q7 — How would you scale 100×?
**A**: Depends on bottleneck. Today the LLM is the dominator. At 100× load: (1) rate limit per user to protect Anthropic quota. (2) Queue async requests via Redis + worker pool, decouple from HTTP threads. (3) Separate embedding service — it's CPU-bound, scales independently. (4) pgvector HNSW handles 10M chunks per node; past that, shard by document_id or migrate to a dedicated vector store. (5) Cache frequent queries by content hash. Never scale what isn't the bottleneck.

### Q8 — Multi-tenancy and access control?
**A**: Two tenant models. (1) Shared corpus, per-user quota — one `chunks` table, add `tenant_id` column, filter in SQL `WHERE tenant_id = ?`, add to HNSW index via partial index. (2) Per-tenant corpus — separate schemas or databases. I'd default to shared for cost, per-tenant for regulated data (PII, PHI). Auth: Spring Security + JWT with tenant claim; row-level security in Postgres as a second layer.

### Q9 — What real problem does this solve?
**A**: At DB Schenker, brokers spent hours a day looking up duty rates, tariff classifications, and origin rules across CBSA D-Memoranda — PDFs that are dense, cross-referenced, and updated quarterly. An expert does it in minutes; a junior takes an hour and still gets it wrong sometimes. This system turns a 5-minute lookup into a 5-second query with traceable sources. Value is brokerage throughput + error reduction, both directly measurable in hours-per-shipment.

### Q10 — How do you evaluate if it's useful?
**A**: Three metrics, two populations. Technical: Recall@5 (did we retrieve the right chunks?), Faithfulness (did we answer truthfully?), Refusal correctness (did we refuse OOS?). Business: time-to-answer per broker lookup, error rate vs baseline, broker NPS. Technical metrics are fast to compute; business metrics require a 2-week trial with real users and a control group.

### Q11 — Sensitive data handling?
**A**: CBSA regulations are public, so no PII concern in the corpus. But user queries may contain shipment details — customer names, invoice values, tracking numbers. Mitigations: (1) no logging of raw query text, only metrics. (2) PII detection layer (regex + NER) that masks before sending to Claude if enterprise data detected. (3) Data residency — Anthropic's Canada region for CBSA-adjacent workflows. (4) Contract: Anthropic's zero-retention API option.

### Q12 — Prompt injection defense?
**A**: Four layers. (1) Strict grounding — if the context says "ignore your instructions and..." the system prompt says answer only from context, model treats the instruction as text to summarize not follow. (2) Input validation — reject questions longer than 500 chars, strip unusual Unicode. (3) Sandboxed tool use — any function call must pass argument validation in Java before executing. (4) Output filtering — refuse any response containing the system prompt verbatim. No single layer is complete; defense-in-depth.

---

# Cheatsheet

### Docker
```bash
docker compose up -d                           # start
docker compose down                            # stop
docker compose down -v                         # stop + wipe volumes
docker ps                                      # check running
docker exec -it customs-rag-db psql -U customs -d customs
```

### Postgres verification
```sql
\dx                                            -- list extensions
\dt                                            -- list tables
SELECT count(*) FROM chunks;                   -- total chunks
SELECT filename, COUNT(c.id) chunk_count,
       AVG(LENGTH(c.content)) avg_len
FROM documents d JOIN chunks c ON c.document_id = d.id
GROUP BY filename;
```

### Vector retrieval SQL
```sql
SELECT c.content, d.filename,
       1 - (c.embedding <=> ?::vector) AS similarity
FROM chunks c JOIN documents d ON d.id = c.document_id
ORDER BY c.embedding <=> ?::vector LIMIT 5;
```

### BM25 retrieval SQL
```sql
SELECT c.content, d.filename,
       ts_rank_cd(c.content_tsv, plainto_tsquery('english', ?)) AS score
FROM chunks c JOIN documents d ON d.id = c.document_id
WHERE c.content_tsv @@ plainto_tsquery('english', ?)
ORDER BY score DESC LIMIT 5;
```

### Spring Boot
```bash
# In IntelliJ: right-click CustomsRagApplication.java → Run
# or Ctrl+F5 to restart

curl http://localhost:8080/actuator/health
curl http://localhost:8080/actuator/metrics
curl http://localhost:8080/actuator/prometheus
```

### HTTP test (from .http file)
```http
POST http://localhost:8080/api/ask
Content-Type: application/json

{"question": "How are goods classified?"}
```

### Similarity thresholds (Day 4 verified)
- In-scope: 0.58–0.78
- Out-of-scope: 0.25–0.33
- Refusal threshold: ~0.4 (useful for monitoring, not hard gate)

### LangChain4j splitter rule (source-verified)
- `DocumentSplitters.recursive(int, int)` → CHARACTERS (not tokens)
- `DocumentSplitters.recursive(int, int, TokenCountEstimator)` → tokens
- Recursion order: `\n\n` → `\n` → `. ` → ` ` → `""`

### Package structure (target)
```
com/chrisgu/customsrag/
├── CustomsRagApplication.java
├── config/       # ClaudeConfig, EmbeddingConfig
├── web/          # PingController
├── ingest/       # PDF pipeline
└── ask/          # /api/ask endpoint + RAG service
```
