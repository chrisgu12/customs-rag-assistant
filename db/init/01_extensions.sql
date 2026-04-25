-- Enable pgvector for embedding storage and similarity search
CREATE EXTENSION IF NOT EXISTS vector;

-- Enable pg_trgm / tsvector helpers (for BM25-ish hybrid retrieval later)
CREATE EXTENSION IF NOT EXISTS pg_trgm;
