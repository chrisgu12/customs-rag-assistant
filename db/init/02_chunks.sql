-- Day 2 — demo table for embedding + cosine search
-- In production this would be a Flyway migration (we'll cover that on Day 3/4).

CREATE TABLE IF NOT EXISTS chunks (
    id         BIGSERIAL PRIMARY KEY,
    content    TEXT NOT NULL,
    embedding  VECTOR(384) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- HNSW index for fast approximate nearest-neighbor search using cosine distance.
-- Without this, searching becomes O(n) — every query would scan every row.
CREATE INDEX IF NOT EXISTS chunks_embedding_hnsw
    ON chunks USING HNSW (embedding vector_cosine_ops);
