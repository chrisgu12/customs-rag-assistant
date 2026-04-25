-- Day 5: Add tsvector column + GIN index for BM25 lexical retrieval
-- Hybrid retrieval = vector (HNSW) ∪ BM25 (tsvector+GIN) merged via RRF

ALTER TABLE chunks
    ADD COLUMN IF NOT EXISTS content_tsv TSVECTOR;

-- Backfill existing 690 chunks (one-time)
UPDATE chunks
SET content_tsv = to_tsvector('english', content)
WHERE content_tsv IS NULL;

-- GIN index for fast tsquery matching (sub-ms on 690 chunks, scales to millions)
CREATE INDEX IF NOT EXISTS chunks_content_tsv_gin
    ON chunks USING GIN (content_tsv);

-- Sanity: after running this, every row should have content_tsv populated
-- SELECT count(*) FROM chunks WHERE content_tsv IS NULL;  -- should be 0
