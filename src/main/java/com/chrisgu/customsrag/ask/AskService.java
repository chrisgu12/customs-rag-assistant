package com.chrisgu.customsrag.ask;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
@Slf4j
@Service
@RequiredArgsConstructor
public class AskService {

    private static final int TOP_K = 5;
    private static final int CANDIDATE_K = 50;   // each branch returns 50 candidates, RRF picks top 5
    private static final int RRF_K = 60;         // RRF constant from Cormack 2009
    private static final int MAX_PER_DOCUMENT = 2;  // diversity cap: avoid single mega-doc dominating top-K

    // Question-phrasing words that carry no discriminative signal for BM25.
    // Filtered BEFORE passing to to_tsquery so common-word OR-matches don't flood
    // large documents to the top. Postgres 'english' analyzer also strips these
    // at tsquery parse time — filtering here keeps the query clause small.
    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "the", "is", "are", "was", "were", "be", "been", "being",
            "do", "does", "did", "have", "has", "had",
            "of", "in", "on", "at", "to", "for", "with", "by", "from", "into", "as", "about",
            "and", "or", "but", "if", "than", "then",
            "what", "how", "why", "when", "where", "which", "who", "whom",
            "this", "that", "these", "those",
            "i", "you", "he", "she", "it", "we", "they",
            "can", "could", "should", "would", "will", "shall", "may", "might",
            "not", "no"
    );

    private final EmbeddingModel embedder;
    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper = new ObjectMapper();   // ← 还有这行

    public AskResponse ask(String question, RetrievalMode mode) {
        RetrievedChunk.RagContext ctx = prepareRagContext(question, mode);

        List<dev.langchain4j.data.message.ChatMessage> messages = new ArrayList<>();
        messages.addAll(ctx.systemMsg());
        messages.addAll(ctx.userMsg());

        String answer = chatModel.chat(messages).aiMessage().text();
        return new AskResponse(answer, ctx.citations());
    }

    public SseEmitter askStream(String question, RetrievalMode mode) {
        SseEmitter emitter = new SseEmitter(60_000L);
        long startTime = System.currentTimeMillis();

        RetrievedChunk.RagContext ctx;
        try {
            ctx = prepareRagContext(question, mode);
        } catch (Exception e) {
            emitter.completeWithError(e);
            return emitter;
        }

        try {
            emitter.send(SseEmitter.event()
                    .name("citations")
                    .data(objectMapper.writeValueAsString(ctx.citations())));
        } catch (IOException  e) {
            emitter.completeWithError(e);
            return emitter;
        }

        List<dev.langchain4j.data.message.ChatMessage> messages = new ArrayList<>();
        messages.addAll(ctx.systemMsg());
        messages.addAll(ctx.userMsg());

        streamingChatModel.chat(messages, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String token) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("token")
                            .data(token));
                } catch (IOException e) {
                    emitter.completeWithError(e);
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                try {
                    long latencyMs = System.currentTimeMillis() - startTime;
                    emitter.send(SseEmitter.event()
                            .name("done")
                            .data("{\"latencyMs\":" + latencyMs + "}"));
                    emitter.complete();
                } catch (IOException e) {
                    emitter.completeWithError(e);
                }
            }

            @Override
            public void onError(Throwable error) {
                log.error("streaming error", error);
                emitter.completeWithError(error);
            }
        });

        return emitter;
    }


    private RetrievedChunk.RagContext prepareRagContext(String question, RetrievalMode mode) {
        List<RetrievedChunk> retrieved = switch (mode) {
            case VECTOR -> vectorSearch(question, TOP_K);
            case BM25   -> bm25Search(question, TOP_K);
            case HYBRID -> hybridSearch(question);
        };

        log.info("mode={} retrieved={} topFile={} topScore={}",
                mode, retrieved.size(),
                retrieved.isEmpty() ? "-" : retrieved.get(0).filename(),
                retrieved.isEmpty() ? 0.0 : retrieved.get(0).score());

        String contextBlock = buildContextBlock(retrieved);
        String systemPrompt = """
            You are a customs regulations assistant answering questions about CBSA D-Memoranda.

            Rules:
            1. Answer ONLY using the provided context below.
            2. If the context does not contain the answer, reply exactly: "I don't have that information in the regulations."
            3. Cite sources using bracket notation [1], [2], etc. matching the context chunk numbers.
            4. Do not invent regulation numbers, tariff codes, or section references that are not in the context.
            5. Be concise and professional.
            """;
        String userPrompt = """
            Context:
            %s

            Question: %s
            """.formatted(contextBlock, question);

        List<AskResponse.Citation> citations = new ArrayList<>();
        for (int i = 0; i < retrieved.size(); i++) {
            RetrievedChunk r = retrieved.get(i);
            citations.add(new AskResponse.Citation(
                    i + 1, r.filename(), r.chunkIndex(), r.score(),
                    snippet(r.content())));
        }

        return new RetrievedChunk.RagContext(
                retrieved,
                List.of(SystemMessage.from(systemPrompt)),
                List.of(UserMessage.from(userPrompt)),
                citations
        );
    }


    // ---------- Vector branch ----------
    private List<RetrievedChunk> vectorSearch(String question, int limit) {
        Embedding queryEmbedding = embedder.embed(question).content();
        String vectorLiteral = queryEmbedding.vectorAsList().toString();
        return jdbc.query("""
                SELECT c.id, c.content, d.filename, c.chunk_index,
                       1 - (c.embedding <=> ?::vector) AS score
                FROM chunks c
                JOIN documents d ON d.id = c.document_id
                ORDER BY c.embedding <=> ?::vector
                LIMIT ?
                """,
                (rs, rn) -> new RetrievedChunk(
                        rs.getLong("id"),
                        rs.getString("content"),
                        rs.getString("filename"),
                        rs.getInt("chunk_index"),
                        rs.getDouble("score")),
                vectorLiteral, vectorLiteral, limit);
    }

    // ---------- BM25 branch ----------
    private List<RetrievedChunk> bm25Search(String question, int limit) {
        String orQuery = toOrQuery(question);
        // normalization flag 32 = divide rank by (rank + log(doc length)).
        // Penalizes large docs so hit-dense short chunks rank above term-rich megadocs.
        return jdbc.query("""
                SELECT c.id, c.content, d.filename, c.chunk_index,
                       ts_rank_cd(c.content_tsv, query, 32) AS score
                FROM chunks c
                JOIN documents d ON d.id = c.document_id,
                     to_tsquery('english', ?) AS query
                WHERE c.content_tsv @@ query
                ORDER BY score DESC
                LIMIT ?
                """,
                (rs, rn) -> new RetrievedChunk(
                        rs.getLong("id"),
                        rs.getString("content"),
                        rs.getString("filename"),
                        rs.getInt("chunk_index"),
                        rs.getDouble("score")),
                orQuery, limit);
    }

    // ---------- Hybrid: pull CANDIDATE_K from each, merge via RRF, return TOP_K ----------
    private List<RetrievedChunk> hybridSearch(String question) {
        List<RetrievedChunk> vectorHits = vectorSearch(question, CANDIDATE_K);
        List<RetrievedChunk> bm25Hits   = bm25Search(question, CANDIDATE_K);

        Map<Long, Double> rrfScore = new HashMap<>();
        Map<Long, RetrievedChunk> byId = new HashMap<>();

        addRanks(vectorHits, rrfScore, byId);
        addRanks(bm25Hits,   rrfScore, byId);

        // Sort all candidates by RRF score desc
        List<Map.Entry<Long, Double>> sorted = rrfScore.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .toList();

        // Apply per-document diversity cap while selecting top-K
        Map<String, Integer> perDocCount = new HashMap<>();
        List<RetrievedChunk> selected = new ArrayList<>();
        for (Map.Entry<Long, Double> e : sorted) {
            if (selected.size() >= TOP_K) break;
            RetrievedChunk c = byId.get(e.getKey());
            int count = perDocCount.getOrDefault(c.filename(), 0);
            if (count >= MAX_PER_DOCUMENT) continue;
            perDocCount.put(c.filename(), count + 1);
            selected.add(new RetrievedChunk(
                    c.id(), c.content(), c.filename(),
                    c.chunkIndex(), e.getValue()));
        }
        return selected;
    }

    private void addRanks(List<RetrievedChunk> hits,
                          Map<Long, Double> rrfScore,
                          Map<Long, RetrievedChunk> byId) {
        for (int rank = 0; rank < hits.size(); rank++) {
            RetrievedChunk c = hits.get(rank);
            rrfScore.merge(c.id(), 1.0 / (RRF_K + rank + 1), Double::sum);
            byId.putIfAbsent(c.id(), c);
        }
    }

    // ---------- Helpers ----------
    private String buildContextBlock(List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            sb.append("[").append(i + 1).append("] ")
                    .append("(source: ").append(chunks.get(i).filename()).append(")\n")
                    .append(chunks.get(i).content())
                    .append("\n\n");
        }
        return sb.toString();
    }

    private String snippet(String content) {
        int max = 200;
        return content.length() <= max ? content : content.substring(0, max) + "...";
    }

    record RetrievedChunk(long id, String content, String filename, int chunkIndex, double score) {
        private record RagContext(
                List<RetrievedChunk> chunks,
                List<SystemMessage> systemMsg,
                List<UserMessage> userMsg,
                List<AskResponse.Citation> citations
        ) {}
    }

    private static String toOrQuery(String question) {
        // "What is the duty rate for medicaments?" → "duty | rate | medicaments"
        // Strategy: lower + strip punctuation + drop stop-words + drop short tokens,
        // then OR-join. Keeps BM25 focused on signal-carrying terms.
        String cleaned = question.toLowerCase().replaceAll("[^a-z0-9\\s]", " ");
        String joined = Arrays.stream(cleaned.trim().split("\\s+"))
                .filter(w -> !w.isEmpty())
                .filter(w -> w.length() > 2)
                .filter(w -> !STOP_WORDS.contains(w))
                .collect(Collectors.joining(" | "));
        // Defensive fallback: if user's query is entirely stop-words (unlikely),
        // fall back to naive tokenization so BM25 at least has something to work with.
        return joined.isEmpty()
                ? String.join(" | ", cleaned.trim().split("\\s+"))
                : joined;
    }


}

