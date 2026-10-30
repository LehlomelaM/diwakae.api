# JEV TODO

Track the option of using [Jev](https://jev-ai.pro) (a "System One" decision model) as the
decision layer for the `diwakae-main` routing agent.

## What Jev is

- A typed decision model: send a structured `state` + `questions`, get back typed answers
  (`Choice` / `Score` / `Noul`) with probabilities and confidence.
- Endpoint: `POST /v1/systemone` (Jev AI / TypeSafe), or via OpenRouter's Decisions endpoint.
- Decision-only: it returns **which** route/tool/agent to call; the host still executes.
- Text-only, English-first (fine for our English-typed subagent descriptions).
- Relevant projects:
  - `Pinutss/jev-agent-router` — MCP tool `agent_route` (`task` + `agents`), abstention, one-hop
    fallback, optional local no-key heuristic.
  - `BillionsBobby/JevRouter` — MCP `jev_route`, CLI/SDK/HTTP; routes models/subagents/tools.

## Goal

Let `diwakae-main` ask Jev to pick the `diwakae-*` subagent for a requirement, instead of always
deciding inline from the injected agent descriptions.

## Why (and why maybe not)

- Pros: fast, typed, explainable routing; confidence-gated with abstention/fallback; lower
  latency/cost than an LLM decision at scale; deterministic audit trail.
- Cons: external dependency + API key + network call; opencode agents cannot HTTP from a prompt,
  so Jev must be exposed as a tool; we currently have only ~5 subagents, so the benefit today is
  marginal — Jev pays off as the model/tool/subagent catalog grows.

## Integration options

- [ ] **Option A (recommended) — Jev as an MCP server.**
      - [ ] Add to project `opencode.json`:
            local MCP server running `npx -y github:BillionsBobby/JevRouter serve-mcp`
            (or `jev-agent-router`), with `JEV_API_KEY` / `OPENROUTER_API_KEY` injected via
            `{env:VAR}`; or run offline with the demo/local heuristic provider (no key).
      - [ ] Update `diwakae-main.md` to call `jev_route` with `request` = the requirement and
            `candidates` = the live `diwakae-*` subagent list (name + description).
      - [ ] Use `decision.jev_choice` + confidence; on `no_decision`/low confidence, fall back to
            the existing description-matching, then the no-match -> ask-user rule.
- [ ] **Option B — official Jev Agent Skill** (`npx skills add jev-ai/jev-agent-skill`).
      Calls the API via bash; requires relaxing `diwakae-main`'s `bash: deny` (narrow allow).
- [ ] **Option C — custom opencode plugin** exposing a `jev_route` tool (direct HTTP).
      Most self-contained, no runtime npm/GitHub dependency; most code to maintain.

## Open questions

- [ ] Which integration: A (MCP) / B (skill) / C (plugin)?
- [ ] Do we have a Jev/TypeSafe or OpenRouter key, or should it run offline (no-key heuristic)?
- [ ] Confidence threshold and fallback policy once Jev is wired in.
- [ ] Is routing quality measurably better than the current description-matching with only ~5 agents?

## References

- Routing use case: https://jev-ai.pro/use-cases/routing
- API guide: https://thejevai.com/docs (endpoint `POST /v1/systemone`)
- `Pinutss/jev-agent-router`: https://github.com/Pinutss/jev-agent-router
- `BillionsBobby/JevRouter`: https://github.com/BillionsBobby/JevRouter
