# Git Workflow

Group 3 shares one GitHub repository (NFR-18: regular commits from every member). Rules apply to humans and to Claude Code.

## Branches
- `main` is always compilable and tested. Nobody commits to it directly.
- One branch per feature from `docs/IMPLEMENTATION_PLAN.md`, created from the latest `main`:
  `feature/<name>`, `fix/<name>`, `test/<name>`, `docs/<name>`, `chore/<name>`.
- Keep branches short-lived (one feature). Delete after merge.

```
git switch main
git pull --ff-only
git switch -c feature/domain-model
```

## Commits
Format (Conventional Commits):
```
type(scope): imperative subject, max 72 chars

Optional body: what and why, wrapped at 72. Implements FR-23, FR-24.
```
Types: `feat`, `fix`, `test`, `docs`, `refactor`, `chore`, `build`, `style`, `perf`.
Scopes: `domain`, `repo`, `service`, `routing`, `fuel`, `alerts`, `incident`, `chat`, `sim`, `report`, `ui`, `security`, `db`, `build`, `docs`.

Small-commit rule: one commit per file or logical unit that compiles. Examples for one feature:
```
feat(domain): add Vessel entity with status enum
feat(domain): add Voyage and Waypoint entities
test(domain): cover GeoPoint distance calculation
feat(repo): add VesselRepository interface
feat(repo): add HibernateVesselRepository
test(repo): cover HibernateVesselRepository queries
docs(plan): tick domain-model in implementation plan
```
Bad: `update`, `fixes`, `final version`, one commit with 40 files.

Push after every commit: `git push -u origin <branch>` the first time, then `git push`.

## Pull requests
```
gh pr create --base main --title "feat(routing): visibility-graph routing" --body "Covers FR-23..FR-32. Tested with mvn verify."
```
Body (the template in `.github/pull_request_template.md` is the checklist): summary, FR/NFR IDs covered, how it was tested (`mvn verify` result), screenshots for UI work. Another group member reviews and merges using **Rebase and merge** (keeps the small commits) or **Squash** only for messy branches. After merge:
```
git switch main && git pull --ff-only && git branch -d <branch>
```

## Never
`.idea/`, `*.iml`, `target/`, credentials, `git push --force` on shared branches, `--no-verify`, committing code that does not compile.

## IntelliJ
`.idea/` is ignored. If it was committed earlier: `git rm -r --cached .idea *.iml` then commit `chore: stop tracking IDE files`.
