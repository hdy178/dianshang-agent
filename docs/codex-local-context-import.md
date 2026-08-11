# Codex Local Context Import

Imported on: 2026-08-09

This file is a sanitized index of the local Codex surface for this workspace. It is meant to be safe to reference in future tasks without dumping full private chat logs or credential-bearing config into the prompt.

## Sources

- Codex home: `C:\Users\Lenovo\.codex`
- Active workspace: `C:\Users\Lenovo\Documents\ChatGPT\电商+agent`
- Session index: `C:\Users\Lenovo\.codex\session_index.jsonl`
- Session files: `C:\Users\Lenovo\.codex\sessions`
- User skills: `C:\Users\Lenovo\.codex\skills`
- System skills: `C:\Users\Lenovo\.codex\skills\.system`
- Main MCP config: `C:\Users\Lenovo\.codex\config.toml`
- MCP templates: `C:\Users\Lenovo\.codex\mcp-configs\mcp-servers.json`

## Chat Records

- Session JSONL files found: 92
- Indexed task titles found: 25
- Recent work themes:
  - Current mall/e-commerce project agent integration.
  - Blog building and deployment.
  - Enterprise-grade project workflow.
  - GitHub agent-project discovery for resume use.
  - Superpowers/ECC skill installation.
  - MATLAB MCP setup.
  - Mathematical modeling competition work.
  - Local environment setup scripts and debugging.
  - Math study questions.
  - Hardware troubleshooting.

Sensitive detail policy:

- Full chat logs were not copied into this file.
- One indexed title contained credential-like text; it has intentionally not been reproduced here.
- If a future task needs a specific old task, use the task id or approximate date and read only that session file.

## Enabled MCP Servers

Configured in `C:\Users\Lenovo\.codex\config.toml`:

- `context7`: live library and framework documentation lookup via `@upstash/context7-mcp`.
- `github`: GitHub operations via `@modelcontextprotocol/server-github`.
- `memory`: basic persistent memory server via `@modelcontextprotocol/server-memory`.
- `playwright`: browser automation via `@playwright/mcp`.
- `sequential-thinking`: structured reasoning helper.
- `node_repl`: local Node-backed runtime integrated with the Codex desktop app.

Current feature note:

- `js_repl = false` in the main config.
- `multi_agent` is not enabled in the main config at import time.

## Available MCP Templates

Listed in `mcp-servers.json`; not all are enabled:

- GitHub, Firecrawl, Supabase, Memory, Omega Memory, Sequential Thinking.
- Vercel, Railway, Cloudflare docs/workers/observability.
- ClickHouse, Exa web search, Context7.
- Magic UI, Filesystem, Playwright.
- fal.ai, Browserbase, browser-use.
- DevFleet, token-optimizer, laraplugins, Confluence, EvalView.
- Several templates require replacing placeholder API keys or project refs before use.

## Skills

- User skills found: 96
- System skills found: 6

System skills:

- `imagegen`
- `openai-docs`
- `plugin-creator`
- `review-agent`
- `skill-creator`
- `skill-installer`

High-value user skill groups:

- Engineering workflow: `tdd-workflow`, `test-driven-development`, `verification-before-completion`, `verification-loop`, `systematic-debugging`, `requesting-code-review`, `receiving-code-review`, `using-git-worktrees`, `finishing-a-development-branch`.
- Planning and agent operations: `brainstorming`, `writing-plans`, `executing-plans`, `subagent-driven-development`, `dispatching-parallel-agents`, `team-builder`, `blueprint`, `strategic-compact`.
- Frontend/media: `e2e-testing`, `ui-demo`, `remotion-video-creation`, `video-editing`, `manim-video`, `fal-ai-media`, `liquid-glass-design`.
- Research/content/business: `deep-research`, `market-research`, `exa-search`, `article-writing`, `content-engine`, `crosspost`, `brand-voice`, `investor-materials`, `investor-outreach`.
- Backend/data/security: `postgres-patterns`, `database-migrations`, `docker-patterns`, `deployment-patterns`, `security-review`, `security-scan`, `django-security`, `laravel-security`, `springboot-security`.
- Domain operator workflows: billing, logistics, procurement, inventory, quality, customs, lead intelligence, project flow, Google Workspace.
- Codex/ECC setup: `using-superpowers`, `configure-ecc`, `workspace-surface-audit`, `skill-stocktake`, `writing-skills`, `plugin-creator` via system skills.

## Import Status

This local context has been imported as a workspace reference file. Future work in this workspace can start by reading this file instead of rediscovering the entire Codex home directory.

Recommended next actions:

- Enable `multi_agent = true` if parallel Codex subagents are needed.
- Add only the MCP servers needed for current work; keep the enabled set small.
- Replace any placeholder MCP credentials through secure environment variables, not by hardcoding values in repo files.
- When continuing an old task, read the specific session file by id/date rather than importing all logs wholesale.
