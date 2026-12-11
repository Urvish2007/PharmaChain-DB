# AI Compliance Copilot

The copilot (`POST /api/v1/ai/ask`, page **AI Copilot** in the app) answers questions about the
plant using live database tools, the compliance documents (RAG) and medicine / FDA reference tools.
The model runs on Groq (`GROQ_API_KEY`, `GROQ_MODEL`).

## What it can read

| Tool group | Class | Tools | Sent when |
|---|---|---|---|
| Core | `CoreDataTools` | `getDatabaseOverview`, `searchMedicines`, `getMedicineDetails`, `searchBatches`, `getBatchFullHistory` | always |
| Drug & FDA info | `WebSearchTool` | `searchMedicineInfo`, `searchFdaGuidelines` | always |
| Quality & audit | `QualityAuditTools` | `getQualityChecks`, `getRecalls`, `getAuditTrail`, `getSerialNumbers` | question mentions QC, test, recall, audit, serial, release... |
| Supply chain | `SupplyChainTools` | `searchMaterials`, `getWarehouseStock`, `getFacilitiesAndTransfers`, `getEquipmentStatus` | material, stock, warehouse, facility, equipment, formula... |
| Sales | `SalesTools` | `getSalesSummary`, `getAccounts` | sale, revenue, customer, supplier, invoice... |
| Dashboards | `DashboardAiTools` | `getInventoryShortage`, `getExpiryRisk`, `getBatchTraceability` | shortage, reorder, expiry, risk, trace |
| Staff | `StaffTools` | `getStaff` | ADMIN users only, staff keywords |
| Custom query | `ReadOnlySqlTool` | `describeDatabaseSchema`, `runReadOnlySql` | ADMIN, AUDITOR, QUALITY_ASSURANCE users |

Together these cover every table in `pharma_manufacturing` except `app_user` (logins and password
hashes), which the copilot can never read.

## Why tools are sent per question

Each tool round re-sends the system prompt, every tool definition and all results so far. Groq's
free tier allows about **8,000 tokens per minute**, so sending all 23 tools plus large results
fails with HTTP 413/429. `ComplianceCopilotService.selectTools` therefore sends only the groups a
question needs, and `CompactResultConverter` caps each tool result at
`COPILOT_TOOL_RESULT_MAX_CHARS` (default 4000 characters, about 1,100 tokens) by halving the largest
list and adding a note, so the model knows the data was shortened.

RAG (compliance documents through Ollama embeddings) is only added for regulatory questions, using
a prompt that does **not** force "I don't know" when the documents lack the answer (Spring AI's
default template did, which made the copilot refuse questions its tools could answer). If Ollama is
not running, the question is retried without RAG.

## Safety of `runReadOnlySql`

1. Only ADMIN, AUDITOR and QUALITY_ASSURANCE users.
2. One `SELECT` / `WITH` statement, no semicolons or comments.
3. Deny-list: `app_user`, `password`, every `pg_` object or function, large objects, `dblink`,
   `COPY`, XML query functions, `set_config`, sequence functions, all write and DDL keywords,
   `FOR UPDATE`; `employee_master` only for ADMIN.
4. Runs in a **READ ONLY** transaction with a 5 second `statement_timeout`, always rolled back,
   wrapped in `SELECT * FROM (...) LIMIT 200`. Even if the text filter were bypassed, PostgreSQL
   rejects any write.

## Settings (`.env`)

| Variable | Default | Meaning |
|---|---|---|
| `GROQ_API_KEY` | `not-configured` | Required for the copilot. Get one at console.groq.com |
| `GROQ_MODEL` | `openai/gpt-oss-20b` | `openai/gpt-oss-120b` gives stronger answers |
| `COPILOT_TOOL_RESULT_MAX_CHARS` | `4000` | Raise (e.g. 12000) on a paid Groq tier |

## Example questions

- Give me an overview of the plant
- Tell me everything about Omsergy
- Which medicines contain Metformin, and what are its side effects?
- Show the full history of batch 5001
- Which released batches expire in the next 90 days?
- Which raw materials are below reorder level?
- Top 5 customers by sales value
- Which equipment is overdue for calibration?
- Who changed QC results recently? (audit trail)
- Why can't batch 5003 be sold? (business rules + batch history)

## Tests

- `CopilotGuardsTest`: unit tests for the SQL guard and the result-size cap.
- `BusinessRuleIntegrationTest` (`copilot*` tests): runs every copilot query against the real
  schema in a Testcontainers PostgreSQL, including the role checks.
