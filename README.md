<div align="center">

<h1>💊 PharmaChain</h1>

<p><strong>A Next-Generation Pharmaceutical Supply Chain & Manufacturing Backend</strong></p>

<p>
  <img src="https://img.shields.io/badge/Java-21-orange?style=for-the-badge&logo=openjdk" alt="Java 21"/>
  <img src="https://img.shields.io/badge/Spring_Boot-3.3.4-brightgreen?style=for-the-badge&logo=spring" alt="Spring Boot 3"/>
  <img src="https://img.shields.io/badge/Spring_AI-1.0.1-6DB33F?style=for-the-badge&logo=spring" alt="Spring AI"/>
  <img src="https://img.shields.io/badge/PostgreSQL-16-blue?style=for-the-badge&logo=postgresql" alt="PostgreSQL 16"/>
  <img src="https://img.shields.io/badge/pgvector-Enabled-blue?style=for-the-badge" alt="pgvector"/>
  <img src="https://img.shields.io/badge/React-TypeScript-61DAFB?style=for-the-badge&logo=react" alt="React"/>
  <img src="https://img.shields.io/badge/Docker-Compose-2496ED?style=for-the-badge&logo=docker" alt="Docker"/>
  <img src="https://img.shields.io/badge/CI%2FCD-GitHub_Actions-2088FF?style=for-the-badge&logo=github-actions" alt="CI/CD"/>
</p>

<p><em>Built with Spring Boot, PostgreSQL, and Spring AI</em></p>

</div>

---

## 📋 Table of Contents

- [🌟 The Idea: What is PharmaChain?](#-the-idea-what-is-pharmachain)
- [🏗️ System Architecture](#️-system-architecture)
- [🗄️ Database Schema & Data Flow](#️-database-schema--data-flow)
- [🤖 AI Copilot Architecture](#-ai-copilot-architecture)
- [✨ Core Features](#-core-features)
- [🛠️ Tech Stack](#️-tech-stack)
- [📂 Project Structure](#-project-structure)
- [🚀 Getting Started](#-getting-started)
- [🔐 Demo Accounts](#-demo-accounts)
- [🤖 AI Capabilities Example](#-ai-capabilities-example)

---

## 🌟 The Idea: What is PharmaChain?

PharmaChain is a comprehensive software backend designed for the **Pharmaceutical Manufacturing Industry**. 

In the real world, making medicine is highly regulated by organizations like the FDA. You can't just sell medicine if it hasn't passed Quality Control (QC), and you can't say it was manufactured in the future. 

PharmaChain handles this entire lifecycle:
1. **Procurement**: Buying raw materials.
2. **Manufacturing**: Dispensing those materials to create finished medicine batches.
3. **Quality Control**: Enforcing strict laboratory tests. If a batch fails QC, it **cannot** be sold.
4. **Commerce**: Selling the finished goods to distributors and hospitals.
5. **AI Compliance Copilot**: An intelligent AI assistant built right into the app that can answer questions about live database inventory (e.g., "What is our current shortage?") and explain complex compliance rules using real regulatory documents.

We use **PostgreSQL Database Triggers** to enforce strict FDA-style compliance at the absolute lowest level. The Spring Boot backend acts as a fast, secure, and smart REST API layer on top of this impenetrable database.

---

## 🏗️ System Architecture

PharmaChain follows a robust 3-tier architecture with an embedded AI inference layer, designed for enterprise-grade scalability and strict regulatory compliance.

```mermaid
graph TD
    %% Client Tier
    subgraph Client_Tier [Client Tier]
        ReactUI[React + TypeScript UI<br>Vite / TailwindCSS]
        Dashboards[Real-Time Dashboards<br>Inventory/Expiry/Financial]
        IoTSensors[IoT Sensors<br>Cold-Chain Telemetry]
        ReactUI --- Dashboards
        IoTSensors -.-> ReactUI
    end

    %% Application Tier
    subgraph Application_Tier [Application Tier - Spring Boot 3.3]
        Security[Security Layer<br>JWT / @PreAuthorize]
        Controllers[REST Controllers<br>17 API Endpoints]
        Services[Service Layer<br>Business Logic]
        
        subgraph AICopilot [AI Copilot System]
            SpringAI[Spring AI ChatClient]
            Groq[Groq LLM API]
            Tools["@Tool DB Queries"]
            RAG[pgvector RAG Advisor]
            SpringAI --> Groq
            SpringAI --> Tools
            SpringAI --> RAG
        end

        Security --> Controllers
        Controllers --> Services
        Controllers --> AICopilot
    end

    %% Data Tier
    subgraph Data_Tier [Data Tier - PostgreSQL 16]
        DB[(PostgreSQL Core)]
        Triggers[FDA Compliance Triggers]
        Views[Real-time Views]
        PGVector[(pgvector<br>Compliance Docs)]
        Ledger[(Audit Ledger<br>SHA-256 Crypto)]
        DB --- Triggers
        DB --- Views
        DB --- Ledger
    end
    
    %% AI Inference Tier
    subgraph AI_Tier [AI Inference Tier]
        Ollama[Local Ollama<br>nomic-embed-text]
    end

    %% Connections
    Client_Tier ==>|HTTP / REST + JWT| Application_Tier
    Services ==>|JPA / Hibernate| Data_Tier
    IoTSensors ==>|HTTP POST| Controllers
    Tools -.->|JDBC| Views
    RAG -.->|Similarity Search| PGVector
    RAG <==>|Generate Embeddings| Ollama
    
    classDef ui fill:#61DAFB,stroke:#333,stroke-width:2px,color:#000;
    classDef spring fill:#6DB33F,stroke:#333,stroke-width:2px,color:#fff;
    classDef db fill:#336791,stroke:#333,stroke-width:2px,color:#fff;
    classDef ai fill:#FF9900,stroke:#333,stroke-width:2px,color:#fff;
    
    class ReactUI,Dashboards ui;
    class Security,Controllers,Services spring;
    class DB,PGVector,Triggers,Views db;
    class Groq,Ollama,AICopilot ai;
```

---

## 🗄️ Database Schema & Data Flow

PharmaChain's database is the core of the system. The real business rules live in PostgreSQL triggers, making them impossible to bypass via the API.

```mermaid
erDiagram
    MATERIAL_MASTER ||--o{ MATERIAL_DISPENSING : "dispenses"
    MATERIAL_MASTER ||--o{ WAREHOUSE : "stored in"
    BATCH_MASTER ||--o{ MATERIAL_DISPENSING : "consumes"
    BATCH_MASTER ||--o{ QC_REPORT : "tested by"
    BATCH_MASTER ||--o{ FG_TRANSACTIONS : "sold via"
    BATCH_MASTER ||--o{ RECALL_LOG : "tracked in"
    BATCH_MASTER ||--o{ AUDIT_LEDGER : "audited via"
    PRODUCT_MASTER ||--o{ BATCH_MASTER : "produces"
    EMPLOYEE_MASTER ||--o{ PRODUCTION_LOG : "operated by"
    EQUIPMENT_MASTER ||--o{ PRODUCTION_LOG : "used in"
    ACCOUNT_MASTER ||--o{ TRANSACTIONS : "bills to/from"
    APP_USER ||--o{ EMPLOYEE_MASTER : "authenticates"
    
    BATCH_MASTER {
        string batch_no PK
        string product_id FK
        date mfg_date
        date expiry_date
        string qc_status
    }
    
    WAREHOUSE {
        string lot_number PK
        string material_id FK
        decimal stock_qty
        string status
    }
    
    AUDIT_LEDGER {
        bigint id PK
        string entity_name
        string entity_id
        string event_type
        string data_hash
        string previous_hash
    }
```

### 🛑 FDA Compliance Database Triggers
Every rule is defined **once** (in `db/01_schema_and_data.sql`, plus the calibration rule in `db/03_fda_compliance_triggers.sql`).

| Trigger | Table | What it enforces |
|---|---|---|
| `trg_deduct_stock_on_dispense` | `Material_Dispensing` (BEFORE INSERT) | Locks the lot, blocks over-dispensing and unknown lots, deducts stock |
| `trg_prevent_dispensing_updates` | `Material_Dispensing` (BEFORE UPDATE) | Dispensing records are immutable |
| `trg_sync_material_qa` | `Material_Quality_Check` (AFTER INSERT/UPDATE) | PASSED → lot `QA`, FAILED → lot `R` |
| `trg_sync_product_qa` | `Product_Quality_Check` (AFTER INSERT/UPDATE) | PASSED → batch `QA` (awaiting release), FAILED/RECALLED → `R` |
| `trg_prevent_bad_sales` | `FG_Transaction` (BEFORE INSERT/UPDATE) | Sale only if latest QC = PASSED **and** batch released (`A`), not expired, enough unsold units; sales lines immutable |
| `trg_strict_batch_dates` | `Batch` (BEFORE INSERT / UPDATE OF dates) | No future Mfg date; Exp ≥ Mfg + 6 months |
| `trg_audit_qc_changes` | `Product_Quality_Check` (AFTER UPDATE/DELETE) | Writes `QC_Audit_Log` with the **app user** who made the change |
| `trg_prevent_uncalibrated_equipment` | `Production_Log` (BEFORE INSERT/UPDATE) | Equipment must be in calibration at the step's `Start_Time` |
| `trg_audit_ledger_append_only` | `audit_ledger` | The hash-chained ledger cannot be edited, deleted or truncated |

**Batch status (`Batch.UT_Q_A`):** `UT` under test → `QA` QC passed → `A` released by QA (`POST /api/v1/batches/{id}/qa-release`, role `QUALITY_ASSURANCE` or `ADMIN`) → sellable. `R` = rejected/recalled, `QU` = quarantined.

GMP records (QC reports, dispensing, production logs, sales, recalls, serials) use `ON DELETE RESTRICT`, so deleting a batch can never silently erase them.

---

## 🤖 AI Copilot Architecture

The AI Copilot uses a **dual-pathway RAG + Tool Calling** architecture. Every question is handled by exactly the right mechanism:

```mermaid
flowchart TD
    User([User Prompt<br>e.g., 'What is our inventory shortage?']) --> ChatClient[Spring AI ChatClient]
    
    subgraph AI_Engine [AI Decision Engine]
        ChatClient -->|LLM Reasoning| Groq(Groq API<br>LLaMA/Gemma)
        Groq -->|Needs Live Data| ToolCalling{Tool Calling}
        Groq -->|Needs Compliance Info| RAG{RAG Pathway}
    end
    
    subgraph Live_Data [PostgreSQL Live Data Tools - read-only, chosen per question]
        ToolCalling -->|always| Core(CoreDataTools<br>overview, medicines, batches, full batch history)
        ToolCalling -->|QC / recall / audit| QA(QualityAuditTools)
        ToolCalling -->|materials / stock / equipment| Sup(SupplyChainTools + DashboardAiTools)
        ToolCalling -->|sales / customers| Sales(SalesTools)
        ToolCalling -->|ADMIN, AUDITOR, QA only| SQL(ReadOnlySqlTool<br>guarded SELECT)

        Core --> DB[(pharma_manufacturing<br>all tables except app_user)]
        QA --> DB
        Sup --> DB
        Sales --> DB
        SQL --> DB
    end

    subgraph Compliance_RAG [Compliance Document RAG]
        RAG --> Embed[Ollama Embeddings]
        Embed --> PGV[(pgvector<br>FDA Guidelines PDF Chunks)]
    end
    
    subgraph Web_Search [External Information]
        ToolCalling -->|"@Tool"| Web(searchMedicineInfo / searchFdaGuidelines)
        Web --> Internet((Live Web/FDA.gov))
    end
    
    DB --> Synthesis
    PGV --> Synthesis
    Internet --> Synthesis
    
    Synthesis[Groq LLM Context Synthesis] --> Response([Formatted Markdown Response<br>with Tables & Citations])
```

Full tool list, token-budget design and the safety rules of the custom-query tool:
[docs/AI-COPILOT.md](docs/AI-COPILOT.md).

---

## ✨ Core Features

- 🔐 **Role-Based Security (JWT)**: Strict access control. A Warehouse Manager can create batches, but only a QC Analyst can submit lab results.
- 🛑 **Database-Level FDA Compliance**: Triggers ensure you can't sell untested batches, and stock is automatically deducted when manufacturing.
- 🤖 **Spring AI Copilot (RAG + Tools)**: Ask the system natural questions. It reads live database records (using Tool Calling) and compliance PDFs (using pgvector embeddings) to give you accurate answers.
- 📊 **Real-Time Dashboards**: Track expiring batches, inventory shortages, and full traceability trees for any batch.
- 🚨 **Emergency Recalls**: A single SQL stored procedure instantly quarantines a batch and tracks the recall reason.
- 👥 **Staff Directory**: Secure, admin-only dashboard to manage highly-detailed pharmaceutical HR records.
- ❄️ **IoT Cold-Chain Monitoring**: Real-time telemetry endpoints track temperature excursions and automatically trigger batch quarantines if storage conditions violate safe thresholds.
- ⛓️ **Cryptographic Audit Ledger**: An append-only ledger using SHA-256 hashing to cryptographically link and seal critical supply chain events (QA releases, temperature deviations), ensuring immutable data integrity.
- ✍️ **21 CFR Part 11 Compliant E-Signatures**: QA release workflows require explicit supervisor credentials re-authentication, satisfying FDA electronic signature requirements.

---

## 🛠️ Tech Stack

- **Backend:** Java 21, Spring Boot 3, Spring Data JPA, Spring Security (JWT)
- **AI & ML:** Spring AI, Groq (LLM), Ollama (Local Embeddings), pgvector
- **Database:** PostgreSQL 16 (with custom triggers, views, and functions)
- **Frontend:** React, TypeScript, Vite, Tailwind CSS (located in `/frontend`)
- **Infrastructure:** Docker, Docker Compose, GitHub Actions (CI/CD)

---

## 📂 Project Structure

```text
📁 PharmaChain/
├── 📁 db/                           # Database Scripts
│   ├── 📄 01_schema_and_data.sql    # Tables, Triggers, Views, and Seed Data
│   ├── 📄 02_security_schema.sql    # Login/Auth Tables and Demo Accounts
│   ├── 📄 03_1000_medicines.sql     # Seed Data (1000 medicines)
│   ├── 📄 03_fda_compliance_triggers.sql # Additional Triggers
│   ├── 📄 03_staff_expansion.sql    # Staff Directory HR Expansion
│   └── 📄 04_audit_ledger.sql       # Cryptographic Audit Ledger Tables
├── 📁 frontend/                     # React User Interface
│   ├── 📁 src/                      # React Source Code
│   ├── 📄 package.json              # Node Dependencies
│   └── 📄 tailwind.config.js        # Styling Configuration
├── 📁 src/                          # Spring Boot Backend
│   └── 📁 main/
│       ├── 📁 java/com/pharmachain/ # Java Source Code
│       │   ├── 📁 ai/               # 🤖 Spring AI Copilot & Tools
│       │   ├── 📁 controller/       # 🌐 REST API Endpoints
│       │   ├── 📁 entity/           # 📦 Database Models
│       │   ├── 📁 security/         # 🔐 JWT Authentication
│       │   └── 📁 service/          # ⚙️ Business Logic
│       └── 📁 resources/            
│           ├── 📁 compliance-docs/  # 📄 FDA PDFs (Vectorized for AI RAG)
│           └── 📄 application.yml   # Spring Configuration
├── 📄 docker-compose.yml            # Container Orchestration
├── 📄 pom.xml                       # Maven Dependencies
├── 📄 start_backend.ps1             # Windows Script to Start Backend
├── 📄 test_ai.ps1                   # Windows Script to Test AI Copilot
└── 📄 README.md                     # You are here!
```

---

## 🚀 Getting Started

### 1. Prerequisites
- **Java 21** & **Maven 3.9+**
- **Docker** (to run the database)
- **Node.js 20+** (to run the frontend)
- A Groq API Key (only for the AI Copilot)

### 2. Create your `.env`
```bash
cp .env.example .env
# then put a real secret in .env (the backend refuses to start without JWT_SECRET):
openssl rand -base64 48
```

### 3. Start the Database
`docker compose` mounts `db/` into Postgres, so on the **first** start it loads all 8 scripts automatically (in order, stopping on any error).
```bash
docker compose up -d postgres
```
Using your own Postgres instead? Load everything with one command:
```bash
./db/setup.sh                                   # or: DATABASE_URL="postgresql://user:pass@host:5432/pharmachain" ./db/setup.sh
```
Optional checks:
```bash
psql -h localhost -U postgres -d pharmachain -v ON_ERROR_STOP=1 -f db/demo/verify_business_rules.sql   # 13 assertions
psql -h localhost -U postgres -d pharmachain -f db/demo/rule_violations_demo.sql                        # viva demo: every rule blocking a bad action
```
To wipe and reload the Docker database: `docker compose down -v && docker compose up -d postgres`.

### 4. Start the Backend
```bash
mvn spring-boot:run          # reads .env automatically (spring-dotenv)
```
*(Windows users can run `.\start_backend.ps1` after creating `.env`.)*

The backend API runs on `http://localhost:8081` (Swagger: `http://localhost:8081/swagger-ui.html`).
Or run everything in Docker: `docker compose up -d --build`.

### 5. Start the Frontend
```bash
cd frontend
npm ci
npm run dev
```
The UI is live at `http://localhost:5173` (landing page at `/`, sign in at `/login`, public medicine check at `/tracking`). UI notes: `docs/UI-REDESIGN.md`. Quality checks: `npm run lint` and `npm run build`.

### Configuration reference
| Variable | Default | Purpose |
|---|---|---|
| `JWT_SECRET` | **required** | JWT signing key (32+ chars) |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `localhost` / `5432` / `pharmachain` / `postgres` / `postgres` | Database |
| `PORT` | `8081` | Backend HTTP port (Render sets it automatically) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000` | Browser origins allowed to call the API |
| `SWAGGER_ENABLED` | `true` | Set `false` in production |
| `PGVECTOR_INIT_SCHEMA` | `true` | Creates the `compliance_docs` vector table on startup (needs pgvector) |
| `DEFAULT_FACILITY_ID` | `FAC001` | Facility used when a new batch/purchase does not name one |
| `GROQ_API_KEY` | empty | AI Copilot |

### Deploying to Render
`render.yaml` creates the database, backend and frontend. Render's database starts **empty** - load it once from your machine with the *External Database URL* from the Render dashboard:
```bash
DATABASE_URL="<External Database URL>" ./db/setup.sh
```

---

## 🔐 Demo Accounts

Use these accounts to log into the system and explore different roles:

| Username | Password | Role | Description |
|---|---|---|---|
| `admin` | `Admin@123` | **ADMIN** | Can do everything. |
| `qc.analyst` | `Qc@12345` | **QC_ANALYST** | Submits lab results and handles recalls. |
| `wh.manager` | `Wh@12345` | **WAREHOUSE_MANAGER** | Manages inventory and dispenses materials. |
| `sales.rep` | `Sales@123` | **SALES** | Records sales to hospitals and distributors. |
| `auditor` | `Audit@123` | **AUDITOR** | Strictly Read-Only access. |
| `qa.manager` | `Qa@12345` | **QUALITY_ASSURANCE** | Releases QC-passed batches for sale (with e-signature). |
| `prod.supervisor` | `Prod@123` | **PRODUCTION_SUPERVISOR** | Creates/edits batches, dispenses, generates serial numbers. |

---

## 🤖 AI Capabilities Example

Once logged in, try asking the AI Copilot:
> *"What is our current inventory shortage for raw materials?"*

**How it works:**
1. The AI understands your question.
2. It decides it needs real data, so it executes the `getInventoryShortage` Java Tool.
3. The Tool queries the live PostgreSQL View `v_inventory_shortage`.
4. The AI formats the result into a beautiful, human-readable table.

---

<div align="center">
  <i>Built with ❤️ for Modern Pharmaceutical Operations</i>
</div>
