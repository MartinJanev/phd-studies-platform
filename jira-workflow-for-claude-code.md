# PSF Jira ↔ Git workflow: context for Claude Code

Paste this into a Claude Code session, or save it as a section of `CLAUDE.md`, in the
`phd-studies-platform` repo. It tells Claude Code how Jira tickets connect to branches,
pull requests, merges and completion.

Exported on 2026-12-13. Ticket statuses below date from 2026-12-11, so **re-check them in
Jira before acting** (see "Checking state").

## Setup Claude Code needs

- **Jira:** the Atlassian MCP server, connected with the account that can reach
  `vanesanpoposka.atlassian.net`. Atlassian's hosted server is at
  `https://mcp.atlassian.com/v1/mcp`; check Atlassian's docs for the current setup command.
  Pass `vanesanpoposka.atlassian.net` as `cloudId` on every call.
- **GitHub:** the `gh` CLI, signed in with push access to `MartinJanev/phd-studies-platform`.

## Where things live

| What | Where |
|---|---|
| Jira project | `PSF` ("PhD Studies FINKI") on `vanesanpoposka.atlassian.net`, a team-managed board |
| Board | https://vanesanpoposka.atlassian.net/jira/software/projects/PSF/boards/1 |
| Repo | https://github.com/MartinJanev/phd-studies-platform |
| Integration branch | `develop` (all work branches start here and merge back here) |
| Source of truth for tasks | `docs/TASKS.md` on `develop`; Jira mirrors it |
| Statuses | To Do → In Progress → Done |

People (Jira account IDs, for assigning):

| Person | Account ID |
|---|---|
| Martin Janev (me) | `712020:b2f47868-89a2-4d7d-810e-49e44ba7c97c` |
| Evgenija Grujevska | `712020:969a9228-67e5-46cd-bbcf-39d3c270a66f` |
| Vanesa Poposka | `712020:7594f2a5-a7cd-448b-bf25-8eaa5adec386` |

## The lifecycle of one ticket

Every Jira summary starts with its `TASKS.md` reference, for example
`RC.18 — Check mentor eligibility` (PSF-9). Use both the reference and the Jira key.

1. **Start**
   - Move the ticket to **In Progress** (`transitionJiraIssue`, `targetStatus: "In Progress"`).
   - Branch off an up-to-date `develop`:
     - `TASKS.md` RC rows: `fix/RC.<n>-PSF-<key>-<short-name>`
     - everything else: `feature/<ref>-PSF-<key>-<short-name>`, for example
       `feature/A42.1a-PSF-26-activity-definition`
   - The Jira key in the branch name lets Jira show the branch on the ticket, if the
     GitHub for Jira app is installed on the site.
2. **Work**
   - Put the Jira key in commit messages, for example `PSF-9: refuse non-professor mentors`.
   - Follow the rules in the ticket and in `docs/TASKS.md`: a new migration (never edit an
     applied one) plus a constraint test for every rule, strings in all three
     `messages*.properties` bundles, a `@WebMvcTest` for every new controller.
   - **Tick the ticket's row in `docs/TASKS.md` in the same branch**, not in a later PR.
3. **Pull request**
   - Base: `develop`. Title: `<ref> — PSF-<key> <summary>`, for example
     `RC.18 — PSF-9 Check mentor eligibility`.
   - Body: link the Jira ticket. CI runs `./mvnw -B verify`, and CODEOWNERS
     requests review automatically.
4. **Merge**
   - Merge one PR at a time. Before merging the next one, update its branch:
     `git checkout develop && git pull`, then on the branch `git rebase develop`
     (or `git merge develop`), run `./mvnw verify`, and `git push --force-with-lease`
     after a rebase.
   - **Migration numbers:** a migration takes the next free `V<n>` when its task starts.
     If two branches both created the same `V<n>`, rename the later one to the next free
     number before merging, together with its `V<n>_…_tests.sql`.
   - Likely conflicts: `messages*.properties` (keep both sides; the three bundles must
     keep identical keys, a test checks it) and `docs/TASKS.md` (keep both ticks).
5. **Complete**
   - After the PR is merged into `develop`, move the ticket to **Done**.
   - Do not move a ticket to Done before its PR is merged.

## Handoffs between people

Some tickets build on another person's ticket. The ticket's description has a
**Handoff:** line naming it. Before starting such a ticket, check the prerequisite is
Done and merged into `develop`; if not, tell me instead of building on an unmerged branch.

- Evgenija's A42.3–A42.6 build on Martin's A42.1 and A42.2 core.
- Vanesa's A42.1c, A42.1e, A42.1f, A42.2f, A42.7c, A42.8e and A42.8f build on Martin's
  events, screens and intake.
- Vanesa's A42.7d (slice 8 docs) closes last.

## Martin's tickets

| Key | Ref | Task | Due | Status on Dec 11 |
|---|---|---|---|---|
| PSF-9 | RC.18 | Check mentor eligibility | Dec 12 | In Progress |
| PSF-10 | RC.13b | Request for changing subjects after enrollment | Dec 13 | In Progress |
| PSF-16 | RC.16 | Mentor appointment, change and co-mentor (needs agreed design) | Dec 14 | In Progress |
| PSF-12 | RC.7 | Annual report author and recipient (needs professor) | Dec 14 | To Do |
| PSF-13 | RC.14 | One full mentor blocks the preliminary list (needs professor) | Dec 14 | To Do |
| PSF-14 | RC.20 | Mentor capacity per mentor (needs professor) | Dec 14 | To Do |
| PSF-15 | RC.15 | Student status lifecycle, remaining parts (needs agreed design) | Dec 14 | To Do |
| PSF-26 | A42.1a | `activity_definition` table and seed | Dec 12 | To Do |
| PSF-24 | A42.0c | Demo data for slice 8 | Dec 13 | To Do |
| PSF-27 | A42.1b | `activity_event` and its lifecycle | Dec 13 | To Do |
| PSF-29 | A42.1d | Coordinator screens `/activities/**` | Dec 14 | To Do |
| PSF-32 | A42.2a | `activity_submission` schema | Dec 15 | To Do |
| PSF-33 | A42.2b | Submission guard | Dec 15 | To Do |
| PSF-34 | A42.2c | Versioned uploads | Dec 15 | To Do |
| PSF-35 | A42.2d | Student screen `/my/activities` | Dec 16 | To Do |
| PSF-36 | A42.2e | Coordinator intake | Dec 16 | To Do |
| PSF-25 | A42.0d | Store the student's current semester (design with RC.15) | Dec 21 | To Do |
| PSF-1 | — | Bug: add the student's semester and year (same need as A42.0d) | — | To Do |

Suggested merge order for the three in progress: RC.18, then RC.13b, then RC.16.

## All other tickets

| Key | Ref | Owner | Due |
|---|---|---|---|
| PSF-2 | Slice 8 epic (all A42 tasks are its children) | — | Dec 21 |
| PSF-8 | T6.8 | Vanesa | Dec 12 |
| PSF-11 | H.3b | Evgenija | Dec 13 |
| PSF-17 | RC.17 | Evgenija | Dec 14 |
| PSF-22, PSF-23 | A42.0a, A42.0b | Vanesa | Dec 12 |
| PSF-28 | A42.1c | Vanesa | Dec 14 |
| PSF-30 | A42.1e | Vanesa | Dec 16 |
| PSF-31, PSF-37 | A42.1f, A42.2f | Vanesa | Dec 17 |
| PSF-38, PSF-39, PSF-41 | A42.3a, A42.3b, A42.3d | Evgenija | Dec 17 |
| PSF-40, PSF-42 | A42.3c, A42.3e | Evgenija | Dec 18 |
| PSF-43, PSF-44 | A42.5a, A42.5b | Evgenija | Dec 19 |
| PSF-45, PSF-46, PSF-47, PSF-48 | A42.5c, A42.5d, A42.4a, A42.4b | Evgenija | Dec 20 |
| PSF-49, PSF-50, PSF-51, PSF-52, PSF-53 | A42.4c–A42.4e, A42.6a, A42.6b | Evgenija | Dec 21 |
| PSF-54, PSF-55 | A42.7c, A42.7d | Vanesa | Dec 21 |
| PSF-56, PSF-57 | A42.8a, A42.8b | Vanesa | Dec 17 |
| PSF-58 | A42.8c | Vanesa | Dec 18 |
| PSF-59 | A42.8d | Vanesa | Dec 19 |
| PSF-60 | A42.8e | Vanesa | Dec 20 |
| PSF-61 | A42.8f | Vanesa | Dec 21 |

The e-mail tasks (A42.8, PSF-56 to PSF-61) wait on the team's answers to questions E1–E6
in `docs/notes/seminars-conferences-tasks.md`.

**Do not use:** PSF-3 to PSF-7 and PSF-18 to PSF-21. They are old group stories with no
work in them, waiting to be deleted (the Atlassian MCP server has no delete operation;
delete them in Jira's UI).

## Checking state

- My open tickets:
  `project = PSF AND assignee = "712020:b2f47868-89a2-4d7d-810e-49e44ba7c97c" AND statusCategory != Done ORDER BY duedate`
- What is in progress for everyone: `project = PSF AND status = "In Progress"`
- Is a ticket's branch merged? `git branch -r --merged origin/develop | grep PSF-<key>`,
  or `gh pr list --state merged --search "PSF-<key>"`.

## What to ask Claude Code

- "Start PSF-10": move it to In Progress and create the branch from `develop`.
- "Open the PR for PSF-9": push the branch and open a PR into `develop` with the title format above.
- "PSF-9 is merged": confirm the merge with `gh`, then move the ticket to Done.
- "Sync Jira with git": for each In Progress ticket of mine, find its branch and PR, and
  report which are merged but not Done, or Done but not merged. Ask before changing anything.
