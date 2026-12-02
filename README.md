# Java SQL Assistant (Data Copilot)

A safe, Java 17 CLI assistant that translates natural-language questions into read-only SQL queries against an in-memory H2 database, guarded by AST-level validation with JSqlParser.

---

## Overview

**Java SQL Assistant (`pl.plowucha.datacopilot`)** demonstrates a clean Text-to-SQL architecture designed around safety and extensibility. Rather than blindly executing AI-generated SQL, every query passes through a strict Abstract Syntax Tree (AST) validator before reaching JDBC. The application works out of the box offline via a deterministic rule-based engine and seamlessly upgrades to any OpenAI-compatible LLM when an API key is provided.

---

## Key Features

- **Dual-Mode NL-to-SQL Generation (`Strategy` Pattern):** Uses `LlmSqlGenerator` (`java.net.http.HttpClient` + Jackson) when configured and automatically falls back to `SmartFallbackSqlGenerator` offline or on API errors.
- **AST-Level Security Sandbox:** Parses SQL via JSqlParser 4.9 to enforce a single, read-only `SELECT` statement—blocking DML/DDL, stacked queries, and dangerous H2 functions.
- **Live Schema Discovery:** Reads table definitions, data types, primary keys, and foreign keys at runtime via JDBC `DatabaseMetaData`.
- **Pre-Seeded In-Memory Database:** Boots an H2 database with realistic Polish e-commerce data (`klienci`, `produkty`, `zamowienia`).
- **Standalone Fat-JAR:** Packaged with `maven-shade-plugin` for single-command execution (`java -jar`).
- **Formatted CLI Tables:** Renders immutable `QueryResult` records into aligned console tables with row counts and execution timing.

---

## Architecture

```text
pl.plowucha.datacopilot
├── Main.java                          # Interactive CLI loop & strategy fallback handling
├── ai/
│   ├── SqlGeneratorStrategy.java      # Strategy interface for NL-to-SQL translation
│   ├── LlmSqlGenerator.java           # OpenAI-compatible HTTP/JSON generator
│   └── SmartFallbackSqlGenerator.java # Offline Polish/English rule-based generator
├── db/
│   ├── DatabaseManager.java           # H2 in-memory lifecycle, seeding & query execution
│   └── SchemaExtractor.java           # JDBC DatabaseMetaData schema inspector
├── security/
│   └── SqlSecurityValidator.java      # JSqlParser AST validator (single SELECT only)
├── model/
│   └── QueryResult.java               # Immutable Java 17 record for query output
├── exception/
│   └── UnsafeQueryException.java      # Domain exception for blocked queries
└── ui/
    └── ConsoleTableFormatter.java     # Console ASCII table renderer
```

---

## Tech Stack

- **Java 17** (`record`, `HttpClient`, `try-with-resources`)
- **Apache Maven** + **Maven Shade Plugin (`3.6.0`)**
- **H2 Database (`2.2.224`)** — in-memory relational engine
- **JSqlParser (`4.9`)** — SQL AST parsing and visitor traversal
- **Jackson Databind (`2.17.2`)** — JSON payload serialization/deserialization
- **JUnit Jupiter (`5.10.2`)** — 27 unit & parameterized security tests

---

## Quick Start

### 1. Build & Test

```bash
mvn test
mvn package
```

`mvn package` builds a self-contained executable fat-JAR at:
`target/java-sql-assistant-1.0.0-SNAPSHOT.jar`

### 2. Run Offline (Default Mode)

```bash
java -jar target/java-sql-assistant-1.0.0-SNAPSHOT.jar
```

### 3. Run with an LLM API (Optional)

Set `OPENAI_API_KEY` (or `LLM_API_KEY`), plus optional `LLM_API_URL` (defaults to `https://api.openai.com/v1/chat/completions`) and `LLM_MODEL` (defaults to `gpt-4o-mini`):

```powershell
$env:OPENAI_API_KEY = "sk-..."
java -jar target/java-sql-assistant-1.0.0-SNAPSHOT.jar
```

```bash
OPENAI_API_KEY="sk-..." java -jar target/java-sql-assistant-1.0.0-SNAPSHOT.jar
```

### CLI Commands

- Ask questions directly in natural language (e.g., `Pokaż wszystkich klientów z Warszawy`, `Kto co zamówił?`)
- `/schema` — inspect live H2 metadata from `DatabaseMetaData`
- `/examples` — list sample analytical prompts and security test cases
- `/sql <query>` — run raw SQL through the security validator
- `/mode` — display the active `SqlGeneratorStrategy`
- `/help` / `/exit` — show help or quit

---

## Security Sandbox

`SqlSecurityValidator` enforces read-only execution by traversing the parsed JSqlParser AST instead of relying on regex filters:

- **Single Statement Only:** Rejects empty/malformed SQL and stacked queries (`SELECT ...; DROP TABLE ...;`).
- **Strict `SELECT` Whitelist:** Blocks `INSERT`, `UPDATE`, `DELETE`, `DROP`, `ALTER`, `CREATE`, `TRUNCATE`, `MERGE`, `CALL`, `SET`, and standalone `VALUES`.
- **Deep AST Traversal:** Recursively inspects CTEs (`WITH`), `UNION` branches, subqueries, `SELECT ... INTO`, and row-locking clauses (`FOR UPDATE`).
- **Dangerous Function Filtering:** Blocks H2 file and script functions (`CSVWRITE`, `CSVREAD`, `FILE_WRITE`, `FILE_READ`, `RUNSCRIPT`, `LINK_SCHEMA`, `MEMORY_FREE`, `MEMORY_USED`, `SYSTEM_COMBINE_BLOB`, `SYSTEM_COMBINE_CLOB`).
- **Execution Guards:** `DatabaseManager` re-validates every query before execution and enforces `maxRows = 1000` and `queryTimeout = 10s`.
