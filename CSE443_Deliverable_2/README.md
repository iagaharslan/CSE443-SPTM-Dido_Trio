# CSE443 — Term Project Deliverable #2: Software Design Document (SDD)
### Smart Personal Task Manager (SPTM) — "Dido Trio"

| Name Surname | Student ID |
|---|---|
| Zeynep Etik | 220104004035 |
| Sümeyye Dalga | 220104004091 |
| İbrahim Agah Arslan | 220104004077 |

- **Issue Number:** 1.0
- **Issue Date:** 20 December 2026
- **Builds on:** Deliverable #1, Requirements Analysis Document ([`../CSE443_RAD_SPTM.pdf`](../CSE443_RAD_SPTM.pdf))
- **Implementation status:** the backend (Spring Boot) implements the RestApi, AccountManagement, MissionManagement, TaskManagement and Persistence subsystems; the other subsystems are designed in the SDD and marked as planned (SDD Table 6 and Table 17).

## Files

| File | Description |
|---|---|
| `CSE443_SDD_SPTM.docx` | The Software Design Document, written on the course SDD template. |
| `diagrams/*.png` | The 20 UML diagrams used in the document (Figure 1 – Figure 20). |
| `diagrams/src/*.puml` | PlantUML sources of every diagram (`style.iuml` holds the common style). |

## Document structure (template sections)

1. **Introduction** — purpose, 10 design goals (DG-1 – DG-10) derived from NFR-1 – NFR-29, trade-offs, acronyms, references, overview
2. **Current software architecture** — the existing React front-end prototype and a survey of similar systems
3. **Proposed software architecture**
   - 3.1 Overview — client/server, three closed layers per tier, offline-first clients (Fig. 1)
   - 3.2 Subsystem decomposition — 15 subsystems, package diagram and class diagrams (Fig. 2 – 11), mapping of RAD analysis objects to design classes
   - 3.3 Hardware/software mapping — UML deployment diagram (Fig. 12), node assignment, off-the-shelf components and licenses
   - 3.4 Persistent data management — PostgreSQL and SQLite schemas (Fig. 13 – 14), encapsulation, backup and deletion
   - 3.5 Access control and security — access matrix, authentication sequence (Fig. 15), encryption and key management
   - 3.6 Global software control — event-, request- and time-driven control, concurrency issues (Fig. 16 – 18)
   - 3.7 Boundary conditions — start-up, shutdown, failure handling (Fig. 19 – 20), boundary use cases
4. **Subsystem services** — operations of each subsystem and the REST API
5. **Glossary of Terms** — design terms (domain terms are in the RAD glossary)
6. **Traceability** — FR-1 – FR-52 → subsystems and classes, NFR-1 – NFR-29 → design goals and decisions, UC-1 – UC-20 → boundary, control and service classes

## Regenerating the diagrams

Download `plantuml.jar` from https://plantuml.com/download into `diagrams/src`, then:

```bash
cd diagrams/src
java -DPLANTUML_LIMIT_SIZE=8192 -jar plantuml.jar -tpng -o .. *.puml
```

The diagrams use PlantUML's built-in layout engine (`!pragma layout smetana`), so Graphviz is not needed.
