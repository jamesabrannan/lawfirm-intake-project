<!--
File: DESIGN.md
Author: James Brannan
Date: 2026-11-23
Updated: 2026-12-05
Description: Architecture, data models, and execution design of the three law firm demonstrations.
Copyright (c) 2026 James Brannan.
Licensed under the MIT License. See LICENSE in the repository root for the full terms.
SPDX-License-Identifier: MIT
-->

# Law Firm Workflow Demonstrations — Design

This document describes the implemented demonstrations. The Java / Spring Boot design was updated on December 5, 2026 for the A-Number changes on branch `konare-task`; the n8n and notebook descriptions retain their November 24, 2026 review scope. The three major sections follow intake preparation, preliminary research, and memorandum review. Each project runs independently with its own fixtures; their relationship is a business workflow, not an implemented automated integration.

Diagrams render on GitHub. Class and sequence diagrams use UML notation; flowcharts describe workflow routing, and ER diagrams describe relational structure. Class diagrams show selected responsibilities and dependencies rather than every accessor or model field.

All case material is fictional. These prototypes demonstrate software engineering approaches, not validated legal procedures. The author does not have professional legal domain expertise; workflow assumptions and legal outputs require validation with attorneys and law firm staff.

## Contents

- [n8n: Intake preparation](#1-n8n-intake-preparation)
- [Java / Spring Boot: Research memorandum preparation](#2-java--spring-boot-research-memorandum-preparation)
- [Python / Jupyter: Memorandum review](#3-python--jupyter-memorandum-review)
- [Failure handling across the demonstrations](#4-failure-handling-across-the-demonstrations)

Documentation uses Markdown with diagrams. Postman is the demonstration HTTP client, rather than an application dependency. Sequence diagrams simplify the main execution path and show selected failure branches; they do not enumerate every conditional call or exception.

## 1. n8n: Intake preparation

### 1.1 Purpose and boundaries

The workflow prepares intake material for staff review. It combines CSV records, checks for missing documents, extracts PDF text, creates an intake brief, and drafts missing-document and handoff messages. Email artifacts are saved to disk rather than transmitted. A separate AI review gates newly generated brief PDFs; an AI approval is not attorney approval.

The executable definition is [My workflow.json](project/n8n_work/My%20workflow.json). Deployment is defined by [compose.yml](project/n8n_work/compose.yml).

### 1.2 Deployment and storage

```mermaid
flowchart LR
    Staff[Staff browser] -->|localhost:5678| N8N[n8n Docker container]
    N8N -->|Model requests| AI[OpenAI API]
    State[storage/n8n] <-->|/home/node/.n8n| N8N
    Files[storage/files] <-->|/files/output| N8N
    Resources[../resources additional mount] -->|/files/resources| N8N
    Env[Local openai-key.txt] -->|Container environment| N8N
```

The port is published on `127.0.0.1`. Bind mounts preserve n8n configuration and workflow state outside the container. Deleting the container does not itself delete those host folders. They must still be protected and backed up, including configuration needed to decrypt saved credentials.

The current workflow reads CSV and PDF fixtures from `/files/output/resource/`, corresponding to `storage/files/resource/`, and writes artifacts to `/files/output/outbox/`. The additional `/files/resources` mount is not the source path used by those workflow nodes. The repository includes the fictional CSV and PDF fixtures and some generated example outputs. Local n8n configuration, saved credentials, and execution state under `storage/n8n/` are excluded from Git.

#### Technologies and packages

| Technology or package | Role |
| --- | --- |
| Docker Desktop and Docker Compose | Local container execution and bind-mount configuration |
| `n8nio/n8n:latest` | n8n runtime image; the tag does not pin a reproducible version |
| `n8n-nodes-base` | Manual trigger, file reading/writing, CSV/PDF extraction, JavaScript execution, conditions, looping, merging, and text-file conversion |
| n8n OpenAI nodes and OpenAI API | Drafting and reviewing missing-document emails and intake briefs |
| JavaScript and Node.js `Buffer` | Record joining, validation, handoff-message assembly, and local PDF generation |
| CSV, JSON, PDF, and plain text | Input records, exchanged data, source/generated documents, and saved email drafts |

The four OpenAI nodes are configured with `chat-latest`. This is a configured model identifier, not a guarantee of access for another API project. The exported nodes reference a saved n8n OpenAI credential. Compose loads `OPENAI_API_KEY` into the container, but that environment variable does not automatically configure the nodes' selected credentials. No API-key environment expression is present in the exported workflow.

### 1.3 Workflow routing

The screenshot below shows the workflow in the n8n editor. Open the image at full size to inspect individual nodes and connections.

![n8n intake workflow showing CSV ingestion, missing-document requests, brief generation and validation, and paralegal handoff](n8n.png)

[View the full-size workflow screenshot](n8n.png).

The diagram below summarizes the exported node connections. Node groups keep the routing readable alongside the editor screenshot.

```mermaid
flowchart TD
    Start[Manual Execute workflow] --> Read[Read CSV files and extract rows]
    Read --> Join[Combine Records to JSON]
    Join --> Loop[Loop Over Items]
    Loop --> Record[Extract Record and calculate missing documents]
    Record --> Missing{Document request needed?}
    Missing -->|Yes| Email[Create Email]
    Email --> ReviewEmail[Message a model and parse review]
    ReviewEmail --> EmailOK{Review passes?}
    EmailOK -->|Yes| SaveEmail[Save missing-document email text]
    EmailOK -->|No| DocDone[Document Path Complete]
    SaveEmail --> DocDone
    Missing -->|No| DocDone
    Record --> Exists{Brief already created?}
    Exists -->|No| PDFs[Read source PDFs and extract text]
    PDFs --> Evidence[Assemble Brief Evidence]
    Evidence --> Draft[Create Intake Brief and parse draft]
    Draft --> Review[Validate Intake Brief and parse review]
    Review --> Approved{Brief Approved?}
    Approved -->|Yes| SavePDF[Render and save intake brief PDF]
    SavePDF --> Ready[New Brief Ready for Handoff]
    Ready --> Sent{Brief already sent?}
    Exists -->|Yes| Sent
    Sent -->|No| Handoff[Prepare and save paralegal email text]
    Sent -->|Yes| Merge[Join Completed Paths]
    Handoff --> Merge
    Approved -->|No| Reject[Brief Review Rejected]
    Reject --> Merge
    DocDone --> Merge
    Merge --> Loop
```

Both the document-request route and the brief route originate from the extracted intake record. The merge node rejoins routes before advancing the loop; the picture does not promise concurrent execution of external requests.

### 1.4 Logical input model

The CSV files are joined in JavaScript using `contact_id`, not database foreign keys. Duplicate or missing join keys and missing related records cause errors. Pipe-delimited document fields are converted into arrays, and literal `true`/`false` strings are converted to booleans.

```mermaid
classDiagram
    class IntakeWorkItem {
        contact_id
        client
        intake
        clerk_assignment
        paralegal_assignment
        missing_documents
        document_request_needed
    }
    class ClientRecord {
        contact_id
        first_name
        last_name
    }
    class IntakeRecord {
        intake_id
        contact_id
        document_filenames
        expected_document_types
    }
    class ClerkAssignment {
        contact_id
        intake_brief_created
        missing_documents_request_sent_to_client
    }
    class ParalegalAssignment {
        contact_id
        research_memorandum_status
    }
    IntakeWorkItem *-- ClientRecord
    IntakeWorkItem *-- IntakeRecord
    IntakeWorkItem *-- ClerkAssignment
    IntakeWorkItem *-- ParalegalAssignment
```

These are conceptual record shapes implemented as JavaScript objects, not declared application classes. Each input table accepts at most one record per `contact_id`, with duplicates rejected. This fixture model does not support multiple simultaneous intake records for the same client in one run. The missing-document check compares expected types with filenames after removing the intake prefix and `.pdf` suffix. Correct naming is therefore part of the fixture contract; a filename match does not prove document completeness or authenticity.

### 1.5 Brief generation sequence

```mermaid
sequenceDiagram
    actor Staff
    participant Flow as n8n workflow
    participant Files as Mounted files
    participant AI as OpenAI
    Staff->>Flow: Execute workflow
    Flow->>Files: Read CSV records
    Files-->>Flow: Intake work items
    loop Each intake needing a new brief
        Flow->>Files: Read listed PDFs
        Files-->>Flow: PDF bytes
        Flow->>Flow: Extract text and assemble evidence
        Flow->>AI: Request intake brief
        AI-->>Flow: Draft response
        Flow->>Flow: Parse draft
        Flow->>AI: Request brief validation
        AI-->>Flow: Review response
        alt Review approved
            Flow->>Flow: Render brief PDF
            Flow->>Files: Save PDF and applicable handoff text
        else Review rejected
            Flow->>Flow: Record rejection route
        end
    end
```

Before AI review, JavaScript checks required draft fields, client/intake/staff identities, received-document coverage, the missing-document list, hearing-source filenames, and prohibited identifiers. These checks enforce selected structural and consistency rules; they do not establish factual accuracy. The AI review receives both the evidence and the deterministic issues, and any deterministic issue prevents approval.

Missing-document emails follow their own drafting, AI review, parsing, and approval route before saving. Paralegal handoff emails are assembled from record fields in JavaScript rather than generated by AI.

### 1.6 Outputs, failure handling, and tradeoffs

- Output artifacts include intake brief PDFs, missing-document email drafts, and paralegal handoff drafts in `storage/files/outbox/`.
- Status flags control skipping and handoff behavior. The workflow does not implement durable updates to the input CSV files or an external CRM, so reruns should not be assumed idempotent.
- The PDF renderer is local JavaScript and normalizes text to a limited character set. It avoids another rendering service but is not a general document-layout engine.
- Missing related records, unreadable files, model failures, or parse failures can interrupt execution. The explicit rejection route handles a rejected brief review; it is not a general exception recovery system.
- Environment access is enabled in Compose, but the exported OpenAI nodes use saved credentials rather than an API-key expression. Credentials, n8n storage, and execution data belong outside source control. Production use would require access controls, audit policy, durable work state, and domain-approved review criteria.

## 2. Java / Spring Boot: Research memorandum preparation

### 2.1 Architecture and API contract

The application uses Spring MVC, Spring Security, Spring JDBC, Spring AI, SQLite, and PDFBox. Both preparation endpoints run synchronously and require HTTP Basic authentication with the `MEMORANDUM_PREPARER` authority:

| Endpoint | Selection and behavior |
| --- | --- |
| `POST /api/memorandums/prepare` | Processes all `REQUESTED` memorandums assigned to the authenticated staff member under the demo's requestor convention. Identity comes from Spring Security's context. |
| `POST /api/memorandums/prepare/{A-Number}` | Looks up one intake by its unique A-Number, such as `A123-456-789`. Prepares a `REQUESTED` memorandum or returns the existing information for a `COMPLETED` memorandum. |

Neither endpoint requires a body. `{A-Number}` is the exact path-variable name. A-Number is a separate intake field; it does not replace `intake_id`. The single-intake lookup is permission-protected but does not apply the batch endpoint's current-staff assignment filter. POST reflects that preparation creates a PDF and updates database state.

The response is a completion summary rather than a PDF or background-job receipt. Files are stored locally under the configured `memorandum.output-directory`, defaulting to `output/memorandums`.

```mermaid
flowchart LR
    Client[HTTP client] --> Security[Spring Security]
    Security --> Controller[MemorandumController]
    Controller --> Processing[Processing and preparation services]
    Processing <--> DB[(In-memory SQLite)]
    Docs[Classpath PDF fixtures] --> Processing
    Prompts[Classpath prompt templates] --> Processing
    Processing <--> AI[OpenAI through Spring AI]
    Processing <--> CL[CourtListener API]
    Processing --> PDF[Local memorandum PDFs]
    Processing --> Logs[Console and rolling file logs]
```

#### Technologies and dependencies

| Technology or library | Role |
| --- | --- |
| Java 17 and Maven | Language target, dependency management, build, and local execution |
| Spring Boot 4.1.2 and Spring MVC | Application configuration, embedded web application, and REST endpoint |
| Spring Security | HTTP Basic authentication, JDBC user lookup, and authority checks |
| Spring Boot validation starter and Jakarta Validation | Method-argument required-value and A-Number format constraints |
| Spring JDBC and HikariCP | Parameterized database access and the single-connection pool |
| SQLite and Xerial SQLite JDBC 3.51.0.0 | In-memory relational database and JDBC driver |
| Spring AI 2.0.1 | OpenAI integration, `ChatClient`, and `BeanOutputConverter` |
| Jackson | JSON serialization, mapping, and field annotations |
| Apache PDFBox 3.0.7 | PDF text extraction and memorandum rendering |
| Spring `RestClient`, JDK `HttpClient`, and `JdkClientHttpRequestFactory` | CourtListener HTTP requests |
| Spring AI OpenAI transport using OkHttp | OpenAI requests and per-attempt HTTP metadata interception |
| SLF4J and Logback | Application logging, console output, and rolling log files |
| OpenAI and CourtListener APIs | AI processing and preliminary opinion-search results |

The Maven project declares `spring-boot-starter-webmvc`, `spring-boot-starter-validation`, `spring-boot-starter-jdbc`, `spring-boot-starter-security`, `org.xerial:sqlite-jdbc`, `spring-ai-starter-model-openai`, and `org.apache.pdfbox:pdfbox`. The `spring-ai-bom` manages Spring AI versions, and `spring-boot-maven-plugin` supports packaging and execution. Supporting libraries such as HikariCP, Jackson, SLF4J, Logback, and OkHttp are supplied through the dependency stack rather than separate application declarations.

Test dependencies are `spring-boot-starter-webmvc-test` and `spring-security-test`. Tests use JUnit Jupiter, Mockito, AssertJ, Spring test utilities and MockMvc, and Logback test appenders. Versions not explicitly pinned here are managed by the Maven dependency configuration.

The configured OpenAI model is `gpt-6.2-sol`; availability depends on the API project. This document records configuration rather than promising model access.

#### Response contract

No request body is required. Successful processing returns `status: "completed"` with a `memorandums` array. For example, a request that completes one selected memorandum returns:

```json
{
  "status": "completed",
  "memorandums": [
    {
      "memorandumId": 1,
      "intakeId": "I-204",
      "status": "COMPLETED",
      "filename": "memorandum-1-example.pdf"
    }
  ]
}
```

The example filename is illustrative. Both endpoints return `MemorandumPreparationResponse`, whose `memorandums` list contains `MemorandumPreparationResult` entries. The outer lowercase `completed` describes the request outcome; each inner uppercase `COMPLETED` is a `MemorandumStatus` enum value. The response does not use `created` or `already_completed`. A single-intake request returns one entry whether newly prepared or previously completed. Filename is the saved file name, not PDF bytes or a download URL.

No eligible batch assignments returns `{"status":"no_work","memorandums":[]}`. A missing single-intake match returns HTTP 404 rather than `no_work`. Missing or invalid credentials produce HTTP 401; an authenticated caller without the required authority receives HTTP 403. `MemorandumController` translates two specific exceptions:

| Exception and handler | HTTP status | JSON response |
| --- | --- | --- |
| `ConstraintViolationException` handled by `handleInvalidANumber()` | 400 | `{"message":"A-Number must use the format A123-456-789"}` |
| `EmptyResultDataAccessException` handled by `handleIntakeNotFound()` | 404 | `{"message":"No intake record found for the supplied A-Number"}` |

These custom responses omit the request path and timestamp. Other processing failures propagate; this is not a general exception-translation framework. Earlier completed memorandums remain completed if a later memorandum fails.

### 2.2 Security design and demo decisions

Security is implemented in [SecurityConfig.java](project/spring-boot-work/legal-research/src/main/java/com/demo/legalfirm/config/SecurityConfig.java). The demo retains authentication and permission checks while simplifying credential management and browser-request defenses for direct local execution with Postman.

| Concern | Implemented behavior | Design decision and boundary |
| --- | --- | --- |
| Authentication | HTTP Basic backed by `JdbcUserDetailsManager`; email identifies the seeded user | An inspectable authentication path without an identity-provider integration |
| Password verification | A delegating encoder receives seeded passwords prefixed with `{noop}` | Fictional demo credentials are plain text; this does not provide password hashing |
| Endpoint permission | `/api/memorandums/**` requires the exact `MEMORANDUM_PREPARER` authority; other requests require authentication | Successful login alone does not grant memorandum preparation access |
| Work selection | Batch selection derives email from the security context and filters `REQUESTED` work by assigned paralegal/requestor; single-intake selection uses a parameterized A-Number query | Both require `MEMORANDUM_PREPARER`; the single-intake lookup does not restrict results to the caller's assignments |
| Session management | `SessionCreationPolicy.STATELESS` | Authentication does not create a server-side login session; callers supply credentials on requests |
| CORS | Credentialed browser requests from HTTP/HTTPS `localhost` origins on any port; POST and an explicit header list on memorandum routes | Illustrates a separate local GUI; it is an origin policy, not a network binding or caller-IP restriction |
| CSRF | Disabled globally in the security filter chain | Deliberate simplification for direct Postman POST requests without a CSRF-token exchange |

#### Why CSRF is disabled here

The controlled demonstration uses Postman with HTTP Basic and disables CSRF to avoid a token-exchange step. A deployed browser client would need a CSRF decision based on its actual authentication model. Stateless sessions and CORS do not remove CSRF exposure when a browser automatically resends credentials, including browser-managed Basic authentication. The configured CSRF header names do not provide protection while CSRF validation is disabled.

#### Request security sequence

```mermaid
sequenceDiagram
    actor Caller as Postman / HTTP client
    participant Filter as Spring Security filter chain
    participant Users as JDBC user details
    participant Work as Work selection service
    participant Cases as Case details repository
    Caller->>Filter: POST with HTTP Basic credentials
    Note over Caller,Filter: Demo: no CSRF token required
    Filter->>Users: Look up email, password, and authority
    Users-->>Filter: Seeded user details
    alt Credentials missing or invalid
        Filter-->>Caller: 401 Unauthorized
    else Authenticated without required authority
        Filter-->>Caller: 403 Forbidden
    else Authenticated with MEMORANDUM_PREPARER
        Filter->>Work: Continue through controller and processing service
        alt Batch endpoint
            Work->>Work: Read identity from security context
            Work->>Cases: Find REQUESTED work for current staff email
            Cases-->>Work: Matching requestor assignments
        else A-Number endpoint
            Work->>Cases: Find one memorandum by A-Number
            Cases-->>Work: CaseDetails or not-found exception
            Note over Work,Cases: No current-staff assignment filter on this lookup
        end
        Note over Work,Cases: Preparation follows the selected work
    end
```

#### Verification and production boundary

The security integration tests cover missing/invalid credentials, seeded JDBC authentication, denied roles, absence of an authentication session, approved and rejected CORS origins, and required authentication even with an approved origin.

Before deployment, replace seeded plain-text credentials with a suitable identity and password-storage design, use HTTPS, select exact approved GUI origins, and decide CSRF handling from the actual client authentication model. CORS does not restrict the Java server to localhost. Production authorization would also need domain-approved assignment and access rules; the current requestor filter is not a complete law firm permissions model.

### 2.3 Service responsibilities and dependencies

```mermaid
classDiagram
    class MemorandumController {
        +prepare() MemorandumPreparationResponse
        +prepare(String aNumber) MemorandumPreparationResponse
        +handleInvalidANumber(ConstraintViolationException) ResponseEntity
        +handleIntakeNotFound(EmptyResultDataAccessException) ResponseEntity
    }
    class MemorandumProcessingService {
        +prepareForCurrentStaff() MemorandumPreparationResponse
        +prepareForParticularIntake(String a_number) MemorandumPreparationResponse
    }
    class MemorandumWorkService {
        +findRequestedForCurrentStaff() List
        +findByA_Number(String a_number) CaseDetails
    }
    class CaseDetailsService {
        +findCaseByA_Number(String a_number) CaseDetails
    }
    class CaseDetailsRepository {
        +findRequestedForStaff(String staffEmail) List
        +findByANumber(String a_number) CaseDetails
    }
    class MemorandumPreparationService {
        +prepare(CaseDetails) void
    }
    class CaseInputService {
        +assemble(CaseDetails) CaseInput
    }
    class PdfDocumentService
    class ResearchPlanningService {
        +createPlan(CaseInput) ResearchPlan
    }
    class CourtListenerResearchService
    class CourtListenerSearchService
    class ResearchEvidenceAssessmentService
    class MemorandumDraftingService
    class MemorandumPdfService
    class MemorandumOutputService
    class MemorandumCompletionRepository
    MemorandumController --> MemorandumProcessingService
    MemorandumProcessingService --> MemorandumWorkService
    MemorandumWorkService --> CaseDetailsService
    CaseDetailsService --> CaseDetailsRepository
    MemorandumProcessingService --> MemorandumPreparationService
    MemorandumPreparationService --> CaseInputService
    CaseInputService --> PdfDocumentService
    MemorandumPreparationService --> ResearchPlanningService
    MemorandumPreparationService --> CourtListenerResearchService
    CourtListenerResearchService --> CourtListenerSearchService
    MemorandumPreparationService --> ResearchEvidenceAssessmentService
    MemorandumPreparationService --> MemorandumDraftingService
    MemorandumPreparationService --> MemorandumPdfService
    MemorandumPreparationService --> MemorandumOutputService
    MemorandumPreparationService --> MemorandumCompletionRepository
```

Work selection is separated from preparation. The preparation service accepts selected `CaseDetails` and coordinates the stages; it does not establish the caller's identity or repeat authorization rules. The single-intake path delegates through `findByA_Number()` and `findCaseByA_Number()` to `findByANumber()`. That repository method uses the same joins and `mapCaseDetails()` as batch retrieval but filters by `i.a_number = ?` without restricting memorandum status. `queryForObject()` raises `EmptyResultDataAccessException` for no match; intermediate services let it propagate to the controller handler. Both queries select `m.filename` and map it to `CaseDetails.memorandumFilename`. Prompt templates live in `src/main/resources/prompts/`.

### 2.4 Relational model

The diagram below describes the Java SQL schema. The notebook has a separate fixture database with the same four-table relationship pattern, but today's Java A-Number column and uppercase status constraints have not been applied to that independent fixture schema. Attributes shown are selected fields from the Java SQL schema. Sensitive fields exist in the fictional database but are not necessary in this diagram.

```mermaid
erDiagram
    users ||--o{ active_intakes : assigned_paralegal
    users ||--o{ active_intakes : assigned_lawclerk
    clients ||--o{ active_intakes : has
    active_intakes ||--o| research_memorandums : has
    users {
        TEXT staff_id PK
        TEXT staff_name
        TEXT email UK
        TEXT role
    }
    clients {
        TEXT contact_id PK
        TEXT first_name
        TEXT last_name
        TEXT email
    }
    active_intakes {
        TEXT intake_id PK
        TEXT a_number UK
        TEXT contact_id FK
        TEXT assigned_paralegal_id FK
        TEXT assigned_lawclerk_id FK
        TEXT status
        TEXT summary
        TEXT document_filenames
        TEXT expected_document_types
    }
    research_memorandums {
        INTEGER id PK
        TEXT intake_id FK, UK
        TEXT research_memorandum_status
        TEXT filename
    }
```

In the demo terminology, the assigned paralegal is the requestor whose email controls work selection; the assigned law clerk appears as preparer metadata. `MEMORANDUM_PREPARER` is an authorization value, not a job title. The current seed data grants that authority to Riley and Jordan, while only Riley is the requestor assigned to the two seeded intakes.

Each intake requires a client and two staff assignments. A unique `intake_id` in `research_memorandums` permits at most one memorandum row per intake. The new `active_intakes.a_number` is `TEXT NOT NULL UNIQUE`, with a SQLite `GLOB` check enforcing exactly `A123-456-789` format. It preserves existing intake IDs and document naming. Fictional fixtures map `I-204` to `A123-456-789` and `I-205` to `A987-654-321`.

`MemorandumStatus` defines `NULL`, `REQUESTED`, and `COMPLETED`. `CaseDetails.memorandumStatus` and `MemorandumPreparationResult.status` use the enum. SQL permits uppercase `REQUESTED`, uppercase `COMPLETED`, or SQL NULL; the mapper represents SQL NULL as `MemorandumStatus.NULL`, not the literal database string `"NULL"`. A NULL-state memorandum is excluded from batch selection and is not prepared by the particular-intake method. Document lists remain delimited text fields rather than normalized document tables.

SQLite is seeded from `schema.sql` and `data.sql` at startup. A single pooled physical connection preserves the in-memory database for the application lifetime. Restarting resets database state but does not remove output PDFs.

### 2.5 End-to-end sequence

The batch path processes each selected requested memorandum sequentially:

```mermaid
sequenceDiagram
    actor Staff
    participant API as Security and controller
    participant Work as Work selection
    participant Prep as Preparation service
    participant DB as SQLite
    participant AI as OpenAI
    participant CL as CourtListener
    participant Files as PDF output
    Staff->>API: POST /api/memorandums/prepare with Basic auth
    API->>DB: Authenticate and load authority
    API->>Work: Find requested work for current staff
    Work->>DB: Query assigned requested memorandums
    DB-->>Work: CaseDetails list
    Work-->>API: Selected work through processing service
    loop Each selected memorandum, sequentially
        API->>Prep: prepare(details) through processing service
        Prep->>Prep: Assemble intake and page-preserving PDF text
        Prep->>AI: Research planning prompt and structured output format
        AI-->>Prep: ResearchPlan JSON
        Prep->>Prep: Convert and validate plan
        Prep->>CL: Paced opinion searches for planned topics
        CL-->>Prep: Preliminary case leads
        Prep->>AI: Assess retrieved evidence against questions
        AI-->>Prep: Evidence assessment JSON
        Prep->>Prep: Convert and validate assessment
        Prep->>AI: Draft from input, plan, leads, and assessment
        AI-->>Prep: Memorandum draft JSON
        Prep->>Prep: Validate draft and render PDF
        Prep->>Files: Save uniquely named PDF
        Prep->>DB: Conditional REQUESTED-to-COMPLETED update
        alt Completion update fails
            Prep->>Files: Attempt removal of newly saved PDF
            Prep-->>API: Propagate failure
        else Completion succeeds
            Prep-->>API: Preparation complete
        end
    end
    API-->>Staff: Completion summary after successful processing
```

The controller delegates the loop to `MemorandumProcessingService`; the sequence groups those entry-point interactions to keep external processing visible. On failure, the successful-summary path is not taken. Earlier completed memorandums are not rolled back if a later one fails.

The particular-intake endpoint shares the preparation pipeline but selects one record and skips regeneration when already completed:

```mermaid
sequenceDiagram
    actor Staff
    participant API as MemorandumController
    participant Process as MemorandumProcessingService
    participant Work as Work and case-detail services
    participant DB as SQLite
    participant Prep as MemorandumPreparationService
    Staff->>API: POST /api/memorandums/prepare/{A-Number}
    API->>Process: prepareForParticularIntake(a_number)
    Note over API,Process: Authentication, authority, and method validation apply
    alt Invalid format
        Process-->>API: ConstraintViolationException
        API-->>Staff: 400 with format message
    else Valid format
        Process->>Work: findByA_Number(a_number)
        Work->>DB: Query memorandum by unique A-Number
        alt No matching memorandum
            DB-->>Work: No rows
            Work-->>API: EmptyResultDataAccessException propagates
            API-->>Staff: 404 with record-not-found message
        else Matching record
            DB-->>Work: CaseDetails including status and filename
            Work-->>Process: CaseDetails
            alt NULL state
                Process-->>API: IllegalStateException propagates
            else REQUESTED or COMPLETED
                opt REQUESTED requires preparation
                    Process->>Prep: prepare(details)
                    Note over Prep,DB: AI stages, PDF save, then COMPLETED and filename update
                    Prep-->>Process: Success with filename set on CaseDetails
                end
                Note over Process: Already COMPLETED reuses stored filename
                Process-->>API: One COMPLETED result including filename
                API-->>Staff: JSON completion summary
            end
        end
    end
```

> [!NOTE]
> The application validates response structure and references in Java and uses AI to assess research evidence before drafting. A separate AI review of the completed memorandum could provide an additional consistency check. Legal authorities, factual support, and conclusions would still require verification and attorney review.

### 2.6 Evidence contracts and validation

`IntakeInput.a_number`, its constructor argument, and `getA_number()` / `setA_number()` carry the stored A-Number. `MemorandumProcessingService` is annotated `@Validated`; `prepareForParticularIntake()` applies `@NotBlank` and `@Pattern(regexp = "A[0-9]{3}-[0-9]{3}-[0-9]{3}")` to its argument. The constraints execute through the Spring-managed service before lookup. There is no A-Number validation annotation on the `IntakeInput` field itself. The database independently enforces required value, format, and uniqueness. These checks validate syntax, not government issuance or real-world identity.

`CaseInput` combines case details, extracted documents, and missing filenames. Documents carry source identifiers and page records. `ResearchPlan` contains topics, questions, queries, and source-attributed facts. CourtListener result models retain retrieved lead information; evidence-assessment models relate research questions to those results. `MemorandumDraft` supplies structured content to the PDF renderer.

```mermaid
classDiagram
    class CaseInput
    class CaseDetails
    class DocumentInput
    class DocumentPageInput
    class ResearchPlan
    class ResearchTopic
    class ResearchFact
    class ResearchEvidenceAssessment
    class ResearchQuestionAssessment
    class MemorandumDraft
    CaseInput --> CaseDetails
    CaseInput "1" *-- "0..*" DocumentInput
    DocumentInput "1" *-- "0..*" DocumentPageInput
    ResearchPlan "1" *-- "1..*" ResearchTopic
    ResearchTopic "1" *-- "1..*" ResearchFact
    ResearchEvidenceAssessment "1" *-- "0..*" ResearchQuestionAssessment
    ResearchPlan ..> CaseInput : grounded in sources
    ResearchEvidenceAssessment ..> ResearchPlan : evaluates questions
    MemorandumDraft ..> ResearchEvidenceAssessment : informed by
```

| AI stage | Inputs | Structured output |
| --- | --- | --- |
| Research planning | Case details and extracted document pages | `ResearchPlan` |
| Evidence assessment | Research plan and CourtListener results | `ResearchEvidenceAssessment` |
| Memorandum drafting | Case input, plan, results, and assessment | `MemorandumDraft` |

Spring AI's `BeanOutputConverter` supplies JSON-format instructions and converts response JSON into Java objects. Application checks then validate selected fields and references. This differs from the notebook's strict API-level JSON schema; format instructions and Java conversion alone do not establish semantic correctness. Research planning requires at least one topic. Although the assessment service handles an empty topic list defensively, the preparation workflow rejects such a plan during planning validation.

An absent local PDF is recorded by filename as a limitation and processing continues. An existing PDF that cannot be read or extracted raises a processing failure.

Unknown source IDs in planned facts fail validation. Missing or invalid page references warn and continue for the demo; a valid page number does not establish that the page supports the statement. CourtListener leads and AI assessments do not independently establish a holding, citation accuracy, or legal applicability.

The current configuration executes at most one planned query per topic, retrieves at most five results per search, and spaces requests by 13 seconds in this JVM. These are demo limits, not guarantees about account-wide rate-limit compliance. PDF extraction reads embedded text and does not perform OCR.

The OpenAI configuration sets `spring.ai.openai.timeout=120s` and `spring.ai.openai.max-retries=2`. CourtListener uses a 10-second connection timeout and a 30-second read timeout, without an application retry loop. Its 13-second pacing controls search spacing, not retries. These settings are not a complete recovery policy or a guarantee of total endpoint duration across AI stages, searches, and transport attempts.

### 2.7 Completion, observability, and deployment tradeoffs

The output PDF is saved before the database update. Completion uses memorandum ID, intake ID, and `REQUESTED` status as conditions, setting status to `COMPLETED` and saving the filename in the same SQL update. If that update fails, preparation attempts to remove the newly written file and propagates the failure, preserving cleanup failures as suppressed exceptions. Filesystem and database writes are not one atomic transaction; process crashes can still leave orphan files.

After completion succeeds, `MemorandumPreparationService.prepare()` sets the saved filename on the in-memory `CaseDetails`. Both processing methods include it in the response, and previously completed records obtain it from repository mapping. `MemorandumPdfService.render()` prints `A-Number: <value>` immediately below the title and before the client name, using intake data directly rather than asking the AI to generate the identifier.

There is no `PROCESSING` state or atomic claim before research starts. Overlapping requests may select the same `REQUESTED` memorandum and duplicate expensive work; the conditional completion update detects the later conflict only at the end. Completion is implemented, but this concurrency limitation remains intentionally unchanged.

SLF4J application logging uses Logback to write to the console and `logs/researchmemorandum.log`, with 10 MB rolling files, seven days of history, and a 70 MB total archive cap. OpenAI prompt text and raw response JSON are logged separately for fictional-demo inspection. Shared external HTTP logging records bounded, sanitized transport metadata without bodies or credentials. Production handling would need an approved sensitive-data policy.

Synchronous processing keeps the demonstration easy to follow. A deployed service should use asynchronous jobs, persistent status, controlled retries, concurrency limits, and result retrieval. Those capabilities are proposals, not present endpoints. A persistent database and durable document storage would also be needed. The demo's plain-text seeded passwords and disabled CSRF protection are not suitable production defaults.

### 2.8 Test coverage

Tests cover authentication/authorization, repositories, case input, AI stages with mocked responses, research processing, and file/completion behavior. The A-Number additions explicitly distinguish format validation from database lookup and constraint enforcement:

| Test class | Relevant tests and assertions |
| --- | --- |
| `MemorandumWorkServiceTest` | `processingRejectsInvalidANumberBeforeLookup` exercises the Spring-managed processing service with null, empty, whitespace, bad prefixes, lowercase, missing hyphens, wrong digit counts, non-digits, surrounding spaces, and a trailing newline. It expects `ConstraintViolationException` and no lookup or preparation. `processingAcceptsValidANumberThroughSpringValidation` accepts typical, all-zero, and all-nine digit groups. `authorizedStaffCanFindCaseByANumber` verifies work-service delegation. |
| `CaseDetailsRepositoryTest` | `databaseRejectsInvalidANumberOnInsertAndUpdate`, `databaseAcceptsValidANumberOnInsertAndUpdate`, and `databaseRejectsDuplicateANumber` exercise actual SQLite constraints. `findsSingleCaseByANumber`, `findsCompletedCaseByANumber`, and `throwsWhenValidANumberDoesNotExist` verify lookup. `findsNoCaseForMalformedANumber` checks no match, not format validation; `mapsSqlNullToNullMemorandumStatus` verifies enum mapping. |
| `SecurityIntegrationTest` | `validANumberProcessesOnlyMatchingIntakeAndReturnsSavedFilename` checks HTTP 200, one correct result, the filename, the database completion update, and that another intake remains requested. `invalidANumberReturnsClearBadRequestWithoutPath` checks HTTP 400 and the exact format message for four malformed values. `unknownANumberReturnsClearNotFoundWithoutPath` checks HTTP 404 for a correctly formatted but absent number. Both error tests exclude `path` and `timestamp`. |
| `MemorandumPdfServiceTest` | `rendersSectionsUnicodeLongLinksAndPageNumbers` extracts the actual first-page PDF text and asserts `A-Number: A123-456-789` appears before `Client: Mateo Santos`. |
| `MemorandumProcessingServiceTest` | `requestedIntakeReturnsCompletedAfterPreparation` and `completedIntakeReturnsCompletedWithoutPreparingAgain` check `COMPLETED` results and filenames for both paths, including skipped regeneration. Batch assertions also use the enum. |
| `CaseDetailsServiceTest` and model tests | `passesThroughCaseLookupByANumber` verifies delegation; `IntakeInputTest.preservesDatabaseFieldsThroughJsonRoundTrip` and updated `CaseInputTest` fixtures verify the A-Number survives JSON conversion. |
| Preparation and completion tests | `MemorandumPreparationServiceTest` checks filename exposure only after successful completion and file cleanup on failure. `MemorandumPreparationIntegrationTest` compares returned filenames with completed database records and generated PDFs. `MemorandumCompletionRepositoryTest` explicitly verifies the stored `COMPLETED` value and filename. |

Repository and HTTP tests use the in-memory fixtures; service-validation tests invoke Spring proxies so validation is actually active. HTTP tests mock the external AI/rendering/output dependencies. PDF tests render locally with PDFBox. SQLite constraint errors currently surface through JDBC as `UncategorizedSQLException`, and database assertions require the `SQLITE_CONSTRAINT` marker. No tests establish that an A-Number is genuinely issued or that generated legal content is correct.

The full suite passed on December 5, 2026 after the coverage expansion: **205 tests, zero failures, zero errors, zero skipped**. Run `mvn test` from `project/spring-boot-work/legal-research/`. This documentation update does not rerun tests.

## 3. Python / Jupyter: Memorandum review

### 3.1 Purpose and execution model

[legal-demo.ipynb](project/jupyter-notebook/summarize-docs-data/legal-demo.ipynb) is an interactive review workflow for an individual staff member. Cells run in order and share Python variables in the kernel. The implementation uses functions from libraries and dictionaries/lists; it does not define an application class hierarchy.

The notebook compares each memorandum with its own intake record and supporting PDFs. It asks for discrepancies, missing information, unsupported conclusions, and recommended revisions, then displays and exports the returned reviews. It does not search CourtListener or independently verify legal authorities.

#### Technologies and packages

| Technology or package | Role |
| --- | --- |
| Python | Notebook execution language |
| JupyterLab and IPython | Interactive workspace, shared kernel state, and `IPython.display` Markdown rendering |
| `python-dotenv` | Loading the local `.env` file |
| `pypdf` | Extracting embedded text from PDFs |
| `openai` | OpenAI Python SDK and Responses API requests |
| `fpdf2` | Exporting review text as PDFs; imported as `fpdf` |
| Standard-library `sqlite3`, `json`, and `pathlib` | Read-only database access, JSON handling, and filesystem paths |
| SQLite, SQL, JSON, Markdown, PDF, and Windows Arial | Fixture storage, queries, payloads, displayed reviews, and exported documents |

The notebook metadata records Python 3.11.4, but does not enforce that version or pin third-party package versions. A fresh installation may differ from the recorded environment. The configured model is `gpt-4.1`; the API project must have access to it.

### 3.2 Data flow and relational inputs

```mermaid
flowchart LR
    Env[Local .env] --> Kernel[Jupyter Python kernel]
    DB[(resources/data.db read-only)] -->|SQL joins| Kernel
    Docs[resources/docs PDFs] -->|pypdf text extraction| Kernel
    Kernel --> Payload[Evaluations JSON grouped by memorandum]
    Payload --> AI[OpenAI Responses API]
    AI --> Reviews[Parsed reviews JSON]
    Reviews --> Display[Markdown notebook display]
    Reviews --> PDF[fpdf2 review PDFs in output]
```

The local database uses the four-table relationship pattern in Section 2.4, with its own unchanged fixture columns and status values; the Java-only A-Number field and uppercase status constraints are not automatically shared. The query starts from `research_memorandums` and uses left joins to intake, client, and two staff aliases, preserving memorandum rows when a join does not match. It excludes passwords and client SSNs from the selected fields. The database connection uses SQLite read-only URI mode and closes in `finally`.

This is a separate fixture database, not a connection to the Java process's in-memory SQLite database. Memorandum filenames in the notebook database must match PDFs supplied in the notebook's `resources/docs` folder. Any transfer of Java outputs and corresponding fixture updates is manual.

### 3.3 Payload and response contracts

The following UML diagram describes JSON/data shapes rather than Python classes.

```mermaid
classDiagram
    class EvaluationPayload {
        evaluations
    }
    class Evaluation {
        memorandum_id
        intake_id
        intake
        memorandum
        supporting_documents
    }
    class MemorandumText {
        status
        filename
        text
    }
    class SupportingDocument {
        filename
        text
    }
    class EvaluationResults {
        reviews
    }
    class Review {
        memorandum_id
        intake_id
        memorandum_filename
        review_memo
    }
    EvaluationPayload "1" *-- "0..*" Evaluation
    Evaluation "1" *-- "1" MemorandumText
    Evaluation "1" *-- "0..*" SupportingDocument
    EvaluationResults "1" *-- "0..*" Review
    Review ..> Evaluation : identifiers link result to input
```

Supporting-document filenames come from each intake's pipe-delimited list. Each evaluation includes only that intake's listed evidence, even though the extraction cell reads all PDFs in the document directory. Missing dictionary entries raise `KeyError`. A convenience cell also assumes the first two memorandum filenames have matching extracted text.

### 3.4 Review sequence

```mermaid
sequenceDiagram
    actor Staff
    participant NB as Notebook kernel
    participant DB as Read-only SQLite
    participant Docs as Local PDFs
    participant AI as OpenAI Responses API
    participant Out as Display and output PDFs
    Staff->>NB: Run cells in order
    NB->>NB: Load .env and define SQL
    NB->>DB: Query memorandum, intake, client, and staff
    DB-->>NB: Rows
    NB->>DB: Close connection
    NB->>Docs: Extract embedded PDF text
    Docs-->>NB: Text keyed by filename
    NB->>NB: Build independent evaluation entries
    NB->>AI: One combined request with strict JSON schema
    AI-->>NB: Response with reviews array
    NB->>NB: Check completion and parse JSON
    loop Each returned review in the display cell
        NB->>Out: Display Markdown
    end
    loop Each returned review in the export cell
        NB->>Out: Export memorandum-ID review PDF
    end
    Out-->>Staff: Review text and local PDF files
```

### 3.5 Review instructions and validation boundaries

The prompt requires independent evaluation of each entry and distinguishes documented evidence, client reports, allegations, assumptions, and conclusions. The prompt instructs the model to treat source text as material to assess rather than instructions. Findings should identify source filenames or intake fields, preserve conflicts, and avoid invented facts, page numbers, and authorities.

The request uses `gpt-4.1`, a strict JSON schema, a 12,000-token output limit, and `store=False`. The latter is a request storage setting, not a blanket claim about provider retention. The notebook checks response completion and parses JSON. The schema constrains output shape, but the current code does not establish that every input has exactly one correctly matched review or that the review is accurate.

### 3.6 Output and operating limitations

The notebook renders review text as Markdown for display. The PDF exporter writes the same text literally using `fpdf2`, so Markdown markers can remain visible. Files are named `memorandum-<id>-review.pdf`; subsequent runs overwrite matching files.

Paths currently assume `D:\lawfirm-intake-project`, and PDF export uses Windows Arial at `C:\Windows\Fonts\arial.ttf`. Portability requires path and font changes. Dependencies include `python-dotenv`, `pypdf`, `openai`, and `fpdf2`, alongside Jupyter.

The combined API request sends all assembled evaluation entries together. Large fixture sets can exceed practical context or output limits; batching, explicit input/output ID reconciliation, durable review status, and stronger export formatting would be future improvements. The notebook is an interactive prototype, without service authentication, background jobs, or an automated integration with the other demos.

An AI-generated review is another aid for human inspection, not independent legal verification. The final review responsibility remains with qualified staff and the supervising attorney.

## 4. Failure handling across the demonstrations

| Demonstration | Implemented behavior | Boundary |
| --- | --- | --- |
| n8n | Review rejection follows explicit routes; malformed records, unreadable files, model failures, and parse errors can interrupt execution | No general recovery workflow or durable assignment-state update; reruns can overwrite named outputs |
| Java | Invalid A-Number validation maps to HTTP 400; missing lookup rows map to HTTP 404. Other exceptions propagate; a failed completion update triggers attempted cleanup of its newly saved PDF | Earlier completed work remains; cleanup can fail, crashes can leave orphan files, and concurrent requests do not reserve work before processing |
| Python notebook | Missing files, missing dictionary entries, incomplete responses, and parse/export failures raise exceptions | Staff must inspect the failure and rerun appropriate cells; shared kernel variables can retain earlier results |

Across the demos, intake and document material included in prompts is transmitted to OpenAI. The Java application sends generated research queries to CourtListener. A read-only notebook database prevents database writes through that connection; it does not keep selected content local. Local artifacts and logs also require appropriate handling. Error handling and retries are simplified for demonstration purposes; none of the demos implements a complete operational recovery system.
