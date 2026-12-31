# Dido Trio — Smart Personal Task Manager

Frontend implementation and Backend/Database handoff package for **Dido Trio** (React 19 + TypeScript + Vite 8 + Tailwind CSS v4).

## Quick Start (Run Frontend Locally)

```bash
# 1. Install dependencies
npm install      # or: pnpm install

# 2. Start the development server
npm run dev
```

Open **http://localhost:8443/** in your browser.

### Useful Scripts

- `npm run dev` — Start Vite dev server on port `8443`
- `npm run build` — Production build (`dist/`)
- `npm run preview` — Preview production build locally
- `npx tsc --noEmit` — TypeScript typecheck

## Backend & Database Handoff Guide

Read **[DIDO_TRIO_BACKEND_AND_DB_HANDOFF.md](./DIDO_TRIO_BACKEND_AND_DB_HANDOFF.md)** for the complete technical specification, including:

- Domain model & Mermaid ER diagram
- Exact frontend TypeScript types
- Ready-to-use PostgreSQL database schema (`CREATE TABLE` + indexes)
- Full REST API contract (`/api/v1`) with request examples
- Business logic rules (GTD clarification, Covey quadrant suggestions, subtask cascade/orphan rules, Undo soft-deletes)
- Step-by-step frontend integration guide & implementation roadmap
