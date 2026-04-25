# Customs Knowledge Assistant

CBSA regulations RAG assistant — Spring Boot 4 + LangChain4j + Claude + pgvector.

## Quickstart

```bash
# 1. Start Postgres + pgvector
docker compose up -d

# 2. Fill in ANTHROPIC_API_KEY in .env (copy from .env.example if needed)

# 3. Run the app (auto-loads .env via spring-dotenv or manual export)
./mvnw spring-boot:run
```

Health check: http://localhost:8080/actuator/health

See [PROJECT_PLAN.md](PROJECT_PLAN.md) for the 14-day build plan, architecture, and interview talking points.

## Stack

- Java 21 · Spring Boot 4.0
- LangChain4j 1.0.0-beta5 (Anthropic Claude, pgvector store, PDFBox parser)
- PostgreSQL 16 + pgvector
- Docker Compose for local DB
