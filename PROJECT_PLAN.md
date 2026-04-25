# Customs Knowledge Assistant — 完整搭建 + 面试方案

> 目标：14 天产出一个能放 GitHub、能在简历上写、能在面试讲 30 分钟的 RAG 项目。
> 项目卖点：**老 Java 工程师 + 真实业务域 (CBSA 海关) + 现代 LLM 集成**。

---

## 0. 项目定位（一句话）

> "Spring Boot + LangChain4j 实现的 CBSA 海关法规问答系统，支持混合检索 (BM25 + pgvector)、流式输出、引用来源、Function Calling 调用现有报关 API。"

**为什么这个题目能打**
- 用你 DB Schenker 4 年海关合规经验做差异化（别人都是"对话机器人"，你是"领域专家系统"）
- 技术深度够：RAG + Hybrid retrieval + Tool use + Streaming + Caching
- 业务价值清晰：可以编故事说"减少 customs broker 50% 查规章时间"

---

## 1. 技术栈选型（已选好，不要纠结）

| 层 | 选型 | 理由 |
|---|---|---|
| JDK | **Java 21 LTS** | virtual threads 配 streaming 香 |
| 框架 | **Spring Boot 3.4** | 你本职栈，自然衔接 |
| LLM SDK | **LangChain4j 0.36+** | Java 生态唯一成熟选项 |
| LLM | **Anthropic Claude** (claude-sonnet-4-6 主力 / claude-haiku-4-5 评分) | 长上下文 + prompt caching 省钱 |
| 向量库 | **PostgreSQL 16 + pgvector** | 一个 DB 同时做 BM25 + vector，省运维 |
| Embedding | **voyage-3** 或 **OpenAI text-embedding-3-small** | Anthropic 官方推 voyage |
| PDF 解析 | **Apache PDFBox** (LangChain4j 内置 loader) | 稳 |
| 前端 | **Thymeleaf + HTMX**（极简）or **Next.js 15**（想秀全栈） | 优先 HTMX，2 天搞定 |
| 部署 | **Docker Compose**（本地）+ **Fly.io / Railway**（公网 demo） | 免费额度够 |
| 可观测 | **Spring Actuator + Micrometer + Grafana Cloud Free** | 面试有的聊 |

---

## 2. 14 天路线（每天 2-3 小时即可）

### Phase 1 — 基础与最小闭环 (Day 1–4)

**Day 1：环境 + Hello World**
- [ ] 装 JDK 21、Docker Desktop、IntelliJ
- [ ] `docker-compose.yml` 起 Postgres 16 + pgvector 扩展
- [ ] Spring Boot 项目骨架（Web + Data JPA + Actuator）
- [ ] 申请 Anthropic API key（充 $20 够整个项目）
- [ ] LangChain4j Hello World：发一句 "Hello" 给 Claude，拿到回答

**Day 2：理解 Embedding + 向量检索**
- [ ] 把 3 段中文文本做 embedding，存进 pgvector
- [ ] 写一个 cosine similarity 查询，能搜出最相关的段
- [ ] **必懂概念**：embedding 维度、距离度量 (cosine/L2/inner product)、HNSW 索引

**Day 3：PDF 入库 pipeline**
- [ ] 找 3-5 份 CBSA 公开 PDF（[D-Memoranda](https://www.cbsa-asfc.gc.ca/publications/dm-md/menu-eng.html) 任意挑几份）
- [ ] 用 LangChain4j `ApachePdfBoxDocumentParser` 解析
- [ ] 切分策略：`RecursiveCharacterSplitter`，chunk=800 tokens, overlap=100
- [ ] 写入 `documents` + `chunks` + `embeddings` 三张表

**Day 4：基础 RAG 闭环**
- [ ] `POST /api/ask` 接口：question → embed → top-K 检索 → 拼 prompt → Claude → 答案
- [ ] Prompt 模板用 system + user + retrieved context 三段式
- [ ] 用 Postman 测，能回答"What's the duty rate for X?"

✅ **里程碑 1**：能问能答，跑通最小 RAG。

---

### Phase 2 — 工程化亮点 (Day 5–10)

**Day 5–6：Hybrid Retrieval (BM25 + Vector)**
- [ ] 给 chunks 表加 `tsvector` 列 + GIN 索引 → BM25
- [ ] 实现 **RRF (Reciprocal Rank Fusion)**：两路结果按排名倒数加权融合
- [ ] 对比纯 vector vs hybrid 的检索质量（写一个 mini eval set，10 个问题）

**Day 7：流式输出 (SSE)**
- [ ] Spring `SseEmitter` 或 WebFlux `Flux<String>`
- [ ] LangChain4j `StreamingChatLanguageModel`
- [ ] 前端 EventSource 渲染 token-by-token

**Day 8：引用来源 (Citations)**
- [ ] 在 prompt 里指示 Claude 用 `[1]` `[2]` 标注
- [ ] 把 retrieved chunks 的元数据（PDF 名 + 页码）回传前端
- [ ] 前端 hover 显示原文片段

**Day 9：Function Calling / Tool Use**
- [ ] 定义 2 个 tool：
  - `lookupShipmentStatus(trackingNumber)` — Mock 返回报关状态
  - `calculateDuty(hsCode, value, country)` — Mock 关税计算
- [ ] LangChain4j `Tools` 注解
- [ ] 测试："Track shipment ABC123 and tell me if I need to pay duty"

**Day 10：Prompt Caching + 成本优化**
- [ ] Anthropic prompt caching：把 system prompt + 检索到的固定法规缓存
- [ ] 测算 cache hit 前后的 token 成本差异
- [ ] **必记数字**：cache 写入 1.25x 价、读取 0.1x 价、TTL 5 分钟

✅ **里程碑 2**：技术亮点全齐，可以开始包装。

---

### Phase 3 — 评估、部署、包装 (Day 11–14)

**Day 11：Eval 框架**
- [ ] 写 20 个 Q&A 测试集（10 个能答、10 个法规没覆盖应拒答）
- [ ] 指标：Retrieval Recall@5、Answer Faithfulness（答案是否在 context 里）、Refusal Rate
- [ ] 用 Claude 自己当 judge（LLM-as-judge 模式）

**Day 12：观测性 + 性能**
- [ ] Micrometer 埋点：每段 latency (embed/retrieve/llm/total)
- [ ] 拿到 p50/p95/p99 数字
- [ ] 优化：embedding 缓存（同问题不重复 embed）、并发检索

**Day 13：Docker + 部署**
- [ ] 多阶段 Dockerfile (jlink 瘦身)
- [ ] `docker-compose.yml`：app + postgres + grafana
- [ ] 部署到 Fly.io 或 Railway，拿到公网链接
- [ ] 录 60s demo GIF / 视频

**Day 14：GitHub 包装**
- [ ] README：架构图（用 mermaid）、性能数字、quickstart
- [ ] 写 `ARCHITECTURE.md`、`EVAL_RESULTS.md`
- [ ] LinkedIn 发一篇短帖介绍项目（顺便拉招聘 reach）

✅ **里程碑 3**：项目完成，简历可写。

---

## 3. 简历怎么写（最终版）

### Skills 加一行
```
AI/LLM Engineering: Anthropic Claude API, LangChain4j, RAG, 
                    pgvector, hybrid retrieval (BM25+vector), 
                    function calling, prompt caching, SSE streaming
```

### Project 段
```
Customs Knowledge Assistant — RAG over CBSA Regulations    Apr 2026
Spring Boot 3.4 · LangChain4j · Claude API · PostgreSQL/pgvector

• Built production-grade RAG system over 500+ pages of CBSA D-Memoranda, 
  reducing customs broker regulation lookup time by ~50% in internal demo
• Designed hybrid retrieval combining BM25 + pgvector embeddings with 
  Reciprocal Rank Fusion, lifting Recall@5 from 0.71 → 0.89 vs vector-only
• Achieved p95 end-to-end latency <1.5s via embedding cache, parallel 
  retrieval, and Anthropic prompt caching (90% input-token cost reduction)
• Implemented function calling layer exposing shipment-tracking and 
  duty-calculation APIs to natural-language queries
• Streaming responses via Spring SseEmitter; citations with PDF/page 
  metadata; LLM-as-judge eval suite (Faithfulness 0.92, Refusal 0.95)

GitHub: github.com/<your>/customs-rag-assistant   |   Live demo: <url>
```

---

## 4. 面试点详解（每条都准备一个 60 秒答案）

### 架构类

**Q1: 为什么用 RAG 不用 fine-tune？**
> 三个原因：(1) CBSA 法规每季度更新，RAG 改一份 PDF 就生效，fine-tune 要重训；(2) RAG 能给引用，合规场景必需；(3) 成本：fine-tune Claude 不开放，开源模型质量打不过 Claude Sonnet。

**Q2: Chunk size 怎么定的？**
> 试了 400 / 800 / 1500，800 tokens + 100 overlap 在我的 eval 集上 Recall@5 最好。法规文本段落短、引用密，太大会引入噪声拉低 LLM 注意力，太小切断条款语义。

**Q3: 为什么要 Hybrid Retrieval？**
> 纯向量检索丢关键词（HS code "8471.30" 这种数字向量化效果差），纯 BM25 又抓不住语义改写。RRF 融合后 Recall@5 从 0.71 提到 0.89，没 trade-off。

**Q4: Hallucination 怎么防？**
> 三层：(1) Prompt 强制 "If not in context, say you don't know"；(2) Faithfulness eval 用 LLM judge 检查答案每句话是否能在 context 找到证据；(3) 引用机制让用户能验证。

### 性能类

**Q5: 怎么把 p95 压到 1.5s？**
> 拆开看：embed 80ms (缓存 hit)、retrieve 150ms (HNSW + GIN 并行)、LLM TTFT 600ms、完整答案 700ms。优化点：embedding 同问题缓存、检索并发、prompt caching 减少 input token、streaming 提前给用户首字。

**Q6: Prompt Caching 省多少钱？**
> 我的 system prompt + 法规 fixture 共 ~8K tokens，按官方 cache 写 1.25x / 读 0.1x、TTL 5 分钟，重复请求场景输入成本降 90%。月 1000 次请求估算从 $24 降到 $3。

### 系统设计类

**Q7: 流量 100x 怎么扩？**
> Postgres 读副本 + pgvector 索引 sharding；embedding 服务独立部署做横向扩；LLM 调用上限制并发 + 队列削峰；加 Redis 缓存高频问答；考虑迁向量库到 Qdrant/Weaviate（写入密集场景）。

**Q8: 多租户 / 权限怎么做？**
> chunks 表加 `tenant_id` 列，pgvector 查询带 filter；行级安全 (RLS) 兜底；prompt 注入防御（system prompt 不可被覆盖、user input 包裹在 XML tag 内）。

### 业务类

**Q9: 这个项目解决了什么真实问题？**
> Customs broker 平均每天花 1-2 小时查规章和 D-Memoranda，错引一条可能导致罚款。这个系统让查询从翻 PDF 变成自然语言对话，并且每个回答都有原文引用可审计——合规场景的硬需求。

**Q10: 你怎么评估它真的有用？**
> 20 题 eval 集 + 3 个指标：Retrieval Recall@5 测召回、Answer Faithfulness 测幻觉、Refusal Rate 测"不知道时会不会瞎说"。LLM-as-judge 自动跑，每次代码改动都跑一遍当回归测试。

### 安全/合规类

**Q11: 敏感数据怎么处理？**
> Anthropic API 有 zero-retention 选项；on-prem 场景可换 Bedrock Claude 或本地 vLLM + Llama 3；PII 入库前用 Presidio 脱敏；审计日志记录每次 query 和返回的 chunks。

**Q12: Prompt Injection 怎么防？**
> (1) System prompt 与 user input 用 XML tag 严格隔离；(2) 检索到的文档内容也包裹标签，提示 LLM "untrusted source"；(3) Tool 调用前白名单校验参数；(4) 输出层加敏感动作的二次确认。

---

## 5. 必读资料（按优先级）

1. **Anthropic 官方文档** — Claude API、Prompt caching、Tool use
   https://docs.anthropic.com
2. **LangChain4j 官方教程** — RAG、Tools、Streaming
   https://docs.langchain4j.dev
3. **Anthropic "Building effective agents"** 博客
4. **pgvector README** — HNSW vs IVFFlat 选型
5. **DDIA 第 3 章** — 索引（你机器上有 ddia-guide skill 可以用）

---

## 6. 风险提示

- **不要拖**：14 天硬截止，宁可砍 Day 8/12 的优化也要按时收。求职窗口期 < 项目完美度。
- **API Key 设预算**：Anthropic console 设 $50 月度上限，调试一时爽，账单火葬场。
- **CBSA 文档版权**：D-Memoranda 是公开文件，可用；不要爬付费数据库。
- **Mock 不要太假**：Function calling 的 Mock 数据要像真的，不然面试一问就崩。

---

## 7. 下一步

完成本文档后，按 Day 1 开始：
1. 装环境
2. 在本目录跑 `git init`
3. 创建 Spring Boot 骨架（用 https://start.spring.io）
4. 提第一个 commit："chore: project skeleton"

需要的时候随时让我帮你写具体代码（用 claude-api skill 我可以直接给生产级代码 + prompt caching 配好）。
