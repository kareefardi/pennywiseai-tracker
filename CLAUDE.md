@AGENTS.md

<!-- xerj:begin (written to CLAUDE.md by `xerj init`; `xerj init --notes --remove` deletes it) -->
## Code search: XERJ

A request may already come with the lines XERJ found for it in this project's files (`N: text` is line N): answer from them, and open or search only what they do not show. `rg` and `grep` results come with the code around the best matches.

With no such lines, start with `xerj search "<2-4 keywords>"` (the matching code, by `path:line`) or `xerj def <symbol>` (a definition); an exact string: `xerj rg <pattern> .`.
MCP: `xerj_search` `{query: "<2-4 keywords>"}`, `xerj_def` `{symbol}`. Index: `xerj autoindex .`; with `--prefix <name>`, pass that name as `prefix` (shell: `--prefix <name>`).
<!-- xerj:end -->
