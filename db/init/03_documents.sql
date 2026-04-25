-- Day 3 — proper RAG schema: documents + chunks with FK

CREATE TABLE IF NOT EXISTS documents (
                                         id           BIGSERIAL PRIMARY KEY,
                                         filename     TEXT NOT NULL UNIQUE,
                                         char_count   INT  NOT NULL,
                                         ingested_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- Drop the Day 2 demo chunks table and recreate with FK to documents.
-- Safe to drop — it only ever held 3 demo rows.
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
