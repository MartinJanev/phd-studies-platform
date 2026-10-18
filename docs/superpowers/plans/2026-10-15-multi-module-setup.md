# Multi-module setup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the repo's docs and conventions module-aware so module 2 (not yet chosen) can start without untangling "admissions is the whole system".

**Architecture:** Documentation and one `pom.xml` description line only. A new note, `docs/notes/adding-a-module.md`, is the single starting point for a new module; `CLAUDE.md`, `docs/TASKS.md`, `README.md` and `docs/notes/onboarding.md` get small edits that point at it. No Java, SQL, template or migration changes.

**Tech Stack:** Markdown; Maven (`./mvnw`, Java 17) only to confirm the pom still builds.

**Spec:** `docs/superpowers/specs/2026-10-15-multi-module-setup-design.md`

## Global Constraints

- Branch: `docs/multi-module-setup`. Never commit to `main`.
- No changes under `src/main/java`, `src/main/resources/db`, `src/main/resources/templates`, `reference/`, `docs/sources/`.
- `CLAUDE.md` stays under **40,000 characters** (measured as characters, not bytes): `python3 -c "print(len(open('CLAUDE.md',encoding='utf-8').read()))"`. It is 37,508 before this plan.
- `artifactId` and `<name>` in `pom.xml` stay `phd-admissions`. The GitHub repo is not renamed.
- Nav bar (`templates/fragments.html`) and `app.title` are not touched.
- Commit messages: English, no Claude/AI attribution trailer of any kind.
- Article citations must match the Правилник: IV = Art. 33–48, V = 49–71, VI = 72–73, VII = 74–88, VIII = 89.
- JDK 17 for Maven: `export JAVA_HOME="$(/usr/libexec/java_home -v 17)"` on macOS.

## Review Focus

1. **A renamed heading breaks an in-page anchor.** `docs/TASKS.md` links to `#open-tasks`; renaming that heading must update the link. Expect: every `](#…)` in TASKS.md resolves to a heading. → check in Task 3.
2. **A relative link from `docs/notes/` is one `../` short or long.** Expect: every relative link in every touched file resolves on disk. → link check in Tasks 1 and 3.
3. **`CLAUDE.md` goes over the 40k-character warning.** Expect: < 40,000 characters after edits. → check in Task 2.
4. **An old sentence contradicts the new rule.** `onboarding.md` says "`model/`, `repository/` and `service/` stay flat", which contradicts `model/<module>/`. Expect: grep finds no "stay flat" claim left unqualified. → check in Task 3.
5. **A wrong article citation in the new note.** Expect: the chapter table's ranges match the list in Global Constraints. → check in Task 1.

The link check used throughout (save once as `$CLAUDE_JOB_DIR/tmp/linkcheck.sh`, or paste inline):

```sh
# usage: sh linkcheck.sh FILE...   — prints BROKEN lines; prints nothing when all resolve
for f in "$@"; do
  d=$(dirname "$f")
  grep -o '](\([^)#h][^)]*\))' "$f" | sed 's/](\(.*\))/\1/; s/#.*//' | sort -u |
  while read -r l; do [ -e "$d/$l" ] || echo "BROKEN $f -> $l"; done
done
```

---

### Task 1: The new note — `docs/notes/adding-a-module.md`

**Files:**
- Create: `docs/notes/adding-a-module.md`

**Interfaces:**
- Produces: the file path `docs/notes/adding-a-module.md` and its section headings `## 1. Where the code goes`, `## 2. Candidate modules`, `## 3. Decide these first`, `## 4. Starting checklist`. Tasks 2 and 3 link to the file (not to the headings).

- [ ] **Step 1: Confirm the file does not exist and the branch is right**

Run: `git branch --show-current && ls docs/notes/adding-a-module.md`
Expected: `docs/multi-module-setup`, then `No such file or directory`.

- [ ] **Step 2: Create the file with exactly this content**

````markdown
# Adding a module

Admissions (Slices 0–6) is **module 1** and is built. The next module is **not chosen yet**.
This note is where module 2 starts: where its code goes, what it may reuse, which chapter of
the Правилник it might come from, and the four decisions to make before writing any schema.

Conventions still live in [`CLAUDE.md`](../../CLAUDE.md) and state in [`TASKS.md`](../TASKS.md);
this note adds only what is specific to *a second module*.

---

## 1. Where the code goes

**Layer first, then module** — the layered Decision in `CLAUDE.md`, the way magisterski
sub-packages `model/{magister,shared,accreditations,…}`.

```
model/                       admissions + the shared kernel — unchanged, no files move
model/<module>/              each new module's entities, e.g. model/thesis/
repository/<module>/
service/<module>/  (+ impl/)
web/<module>/
templates/<module>/
db/migration/                one global sequence (V26, V27, …) — never per-module numbering
```

**Admissions stays flat.** The flat packages mean "admissions + shared kernel". Moving them
would rewrite every import while other branches are open, for no behaviour change.

**The shared kernel** — a module may reference these; a module that needs to *change* one does
so in its own small PR first, because every module depends on it:

| Thing | Where |
|---|---|
| `AppUser`, `CurrentUser`, `ActorRole` | `model/`, `service/`, `workflow/` |
| `StudyProgram`, `Professor`, `Mentor`, `Course` | `model/` |
| `DoctoralStudent` — **the anchor for every post-admission module** | `model/` |
| The guarded-transition pattern: one funnel, a DB guard, an audit table | `ApplicationTransitionService`, V2 |

**Hang off `doctoral_student`, never off `application`.** A post-admission module concerns a
student, and `doctoral_student` is the row that says someone is one. Slice 6 is the one
exception: its gate is `FINAL_ACCEPTED`, which comes before the `doctoral_student` row exists.

**Unchanged for every module:** rules are enforced in the database as well as the domain layer;
every status machine gets its own audit table with actor, timestamp and structured reason;
i18n keys are prefixed by area and go into all three bundles; every migration cites the article
it enforces.

---

## 2. Candidate modules

The professor's specification covers admissions only. The Правилник
([`regulations.pdf`](../sources/regulations.pdf)) continues past it:

| Ch. | Topic | Articles | Exists today |
|---|---|---|---|
| IV | Структура на студиските програми — курсеви, ЕКТС, ментор/коментор, промена на ментор | 33–48 | Partly: Slice 6 subject selection + signing |
| V | Пријава, оцена и одбрана на докторски труд | 49–71 | Nothing |
| VI | Издавање на јавни исправи — уверение, диплома, почести | 72–73 | Nothing |
| VII | Други правила — кредити по семестар, рок за завршување, мирување, прекин, премин, престанок | 74–88 | Nothing |
| VIII | Евиденции — матична книга, досиеја, главна книга на докторирани | 89 | Only `doctoral_student` |

Chapters IX–X (Art. 90–95) are application and transitional provisions, not modules.

**Check the order of articles with plain `pdftotext`**, not `-layout`: `-layout` keeps the two
columns readable but interleaves them, so it scrambles article order across a page.

```sh
pdftotext docs/sources/regulations.pdf /tmp/reg-raw.txt
grep -n '^Член [0-9]*$\|^ *[IVX]*\. ' /tmp/reg-raw.txt
```

---

## 3. Decide these first

Four seams found while preparing for a second module. Each is a decision the module has to
make on purpose, before schema — not a bug to fix now. The options are worked out so nobody
starts from zero.

### 3.1 Identity — one role per account

`app_user.role` is a single column, and V9 ties `CANDIDATE` ↔ `candidate_id` and
`MENTOR` ↔ `mentor_id`. So an enrolled student is still a `CANDIDATE`, and a professor who is a
mentor *and* sits on a совет needs two accounts. Only `SYSTEM_ADMIN` can switch roles (V10).

| Option | What | Cost |
|---|---|---|
| **A — promote on enrollment** | A `CANDIDATE` account becomes `STUDENT` when `ENROLLED` | Smallest; staff still need one account per duty |
| **B — multi-role** | A `user_role` table; the user picks an acting role among those held, like V10's switcher but limited | Matches how professors work; touches V9's CHECKs, `CurrentUser`, `SecurityConfig` |
| **C — derived authority** | `STUDENT` added at login when a `doctoral_student` row exists | No `app_user` change; staff unchanged |

**Thesis commissions (Ch. V) may not be a role at all.** A commission is per case, so a
per-case assignment table may fit better than any of A–C.

### 3.2 The student anchor — `doctoral_student`

`doctoral_student` is keyed on `application_id`, and `doctoral_student_status_ck` (V6) allows
only `'ENROLLED_DOCTORAL'`. The Правилник defines a lifecycle the table cannot yet hold:

| Article | Rule |
|---|---|
| 76(1) | 6 years from the first semester to finish everything, including the defence |
| 76(2) | after that, the student loses the status |
| 76(3) | the совет may extend by at most 2 years, on request, before the рок expires |
| 77 | мирување (studies on hold) — granted by the совет on listed grounds; the 76(1) рок stops running (77(4)); after two semesters the mentor may take someone into the place (77(5)) |
| 78(3)–(4) | reactivate within 15 days of the cause ending, or lose the status |
| 79 | прекин — no semester enrolled, or no obligation met for over 3 semesters; may be resumed |
| 86(2) | when the status ends, the mentor's place is freed |

Read with **TX.8** in `TASKS.md` and question #5 in
[`open-regulatory-questions.md`](open-regulatory-questions.md): what happens to the досие when
an enrollment is reversed is still unanswered.

### 3.3 Mentor of record

The mentor exists only as `application.proposed_mentor_id`. There is no коментор
(Art. 47(2)–(5)) and no change of mentor (Art. 48). Any module that asks "who supervises this
student now" needs a student↔mentor assignment that outlives the application.

### 3.4 Mentor capacity across years

Slots are per конкурс (V3, `call_study_program_mentor`), checked by V3's capacity trigger.
Art. 46(2) adds to the list mentors "за кои се ослободува место", and Art. 86(2) frees a place
when a student's status ends. Today the совет re-states each mentor's slots on each new
конкурс; nothing counts a mentor's current students across конкурси.

---

## 4. Starting checklist

1. **Read the governing chapter** of the Правилник (section 2). The notes are a reading; the PDF
   is the source.
2. **Decide the seams in section 3** that your module touches, and record each decision in
   `CLAUDE.md` as a **Decision:**.
3. **Add the module's glossary** as its own sub-table under the glossary in `CLAUDE.md`. Do not
   invent translations; take terms from the Правилник.
4. **Add a module section to [`TASKS.md`](../TASKS.md)** with its tasks, sizes and blockers.
5. **New actors are rows**, added by migration to `actor_role` (V2) and to `ActorRole`.
6. **Claim the migration number** in the group chat; cite the article in every migration header.
7. **Put new ambiguities** in [`open-regulatory-questions.md`](open-regulatory-questions.md), not in code.
````

- [ ] **Step 3: Check every relative link resolves**

Run: `sh $CLAUDE_JOB_DIR/tmp/linkcheck.sh docs/notes/adding-a-module.md` (create the script from the Review Focus block first if it is not there).
Expected: no output.

- [ ] **Step 4: Check the article ranges (Review Focus 5)**

Run: `grep -n '| IV \|| V \|| VI \|| VII \|| VIII ' docs/notes/adding-a-module.md`
Expected: the five rows show `33–48`, `49–71`, `72–73`, `74–88`, `89` in that order.

- [ ] **Step 5: Commit**

```bash
git add docs/notes/adding-a-module.md
git commit -m "Add docs/notes/adding-a-module.md — where module 2 starts

Where a new module's code goes (layer, then module; admissions stays flat),
the shared kernel, the Правилник chapters after admission, and the four
seams to decide before schema: identity, the doctoral_student anchor,
mentor of record, and mentor capacity across конкурси."
```

---

### Task 2: `CLAUDE.md` — module-aware framing

**Files:**
- Modify: `CLAUDE.md` — "What this project is" (lines 3–8), the layered-structure Decision (around line 410), the glossary heading (line 90)

**Interfaces:**
- Consumes: `docs/notes/adding-a-module.md` from Task 1 (linked by path).

- [ ] **Step 1: Record the starting size**

Run: `python3 -c "print(len(open('CLAUDE.md',encoding='utf-8').read()))"`
Expected: `37508`.

- [ ] **Step 2: Replace "What this project is" paragraph**

Old (exact):

```markdown
A system for managing third-cycle (doctoral / PhD) studies at FINKI, UKIM.
It mirrors the existing university systems for other cycles. The first module in
scope is **admissions** (Запишување студенти на докторски студии): from opening a
call for applications through preliminary lists, appeals, final list, and enrollment.
```

New:

```markdown
A system for managing third-cycle (doctoral / PhD) studies at FINKI, UKIM.
It mirrors the existing university systems for other cycles. It is built as
**modules**. Module 1, **admissions** (Запишување студенти на докторски студии), is
built: from opening a call for applications through preliminary lists, appeals, final
list, and enrollment. **The next module is not chosen yet** — whoever starts it begins
at `docs/notes/adding-a-module.md`, which holds the package rule, the shared kernel, and
the four decisions to make before writing schema.
```

- [ ] **Step 3: Add the module rule under the layered-structure Decision**

Old (exact):

```markdown
**Decision: follow magisterski's layered structure.** This is the chosen convention
for the PhD system, not a suggestion — `model/…`, `repository`, `service` +
`service/impl`, `web`, `config`. Do not organize by domain area the way
common-model does.
```

New:

```markdown
**Decision: follow magisterski's layered structure.** This is the chosen convention
for the PhD system, not a suggestion — `model/…`, `repository`, `service` +
`service/impl`, `web`, `config`. Do not organize by domain area the way
common-model does.

**Decision: layer first, then module** (2026-10-15). A new module's code goes in
`model/<module>/`, `repository/<module>/`, `service/<module>/`, `web/<module>/`,
`templates/<module>/` — as magisterski does with `model/magister`. Admissions stays in
the flat packages, which also hold the shared kernel; it is not moved.
```

- [ ] **Step 4: Mark the glossary as admissions'**

Old (exact):

```markdown
## Glossary (MK → code term)
```

New:

```markdown
## Glossary (MK → code term)

The table below is admissions'. A new module adds its own sub-table beneath it, with terms
taken from the Правилник.
```

- [ ] **Step 5: Check the size (Review Focus 3)**

Run: `python3 -c "print(len(open('CLAUDE.md',encoding='utf-8').read()))"`
Expected: a number below `40000` (about 38,300).

- [ ] **Step 6: Check the referenced path exists**

Run: `ls docs/notes/adding-a-module.md`
Expected: the path is printed.

- [ ] **Step 7: Commit**

```bash
git add CLAUDE.md
git commit -m "CLAUDE.md: admissions is module 1; record the layer-then-module rule

Points the next module at docs/notes/adding-a-module.md, adds the package
Decision (new modules in <layer>/<module>/, admissions not moved), and marks
the glossary as admissions' so new modules add their own sub-table."
```

---

### Task 3: `TASKS.md`, `README.md`, `onboarding.md`, `pom.xml`

**Files:**
- Modify: `docs/TASKS.md` — line 15 anchor; headings at lines 36, 98, 193; new section after line 34's `---`
- Modify: `README.md` — lines 1–4 (title, intro), `## Start here` table, `## Layout` block
- Modify: `docs/notes/onboarding.md` — "These notes" table, "Own your folder"
- Modify: `pom.xml:25`

**Interfaces:**
- Consumes: `docs/notes/adding-a-module.md` from Task 1 (linked by path).

- [ ] **Step 1: `TASKS.md` — add the module overview before "What is built"**

Old (exact, the `---` that precedes `## What is built`, plus the heading):

```markdown
---

## What is built
```

New:

```markdown
---

## Modules

| Module | State |
|---|---|
| **1 — Admissions** | ✅ built — everything below this table is admissions |
| **2 — not chosen** | Start at [`notes/adding-a-module.md`](notes/adding-a-module.md): where the code goes, candidate chapters of the Правилник, and the four decisions to make first. When it is chosen, give it its own *what is built* / *open tasks* sections here |

---

## Module 1 — Admissions: what is built
```

- [ ] **Step 2: `TASKS.md` — rename the other two admissions headings and fix the anchor (Review Focus 1)**

Replace `## Open tasks` with `## Module 1 — Admissions: open tasks`.

Replace `## Appendix — coverage against the professor's specification` with
`## Appendix — admissions coverage against the professor's specification`.

Replace `1. **Pick a task** from [Open tasks](#open-tasks).` with
`1. **Pick a task** from [Open tasks](#module-1--admissions-open-tasks).`

- [ ] **Step 3: Verify every in-page anchor in `TASKS.md` resolves**

Run:

```sh
python3 - <<'EOF'
import re
s = open('docs/TASKS.md', encoding='utf-8').read()
def slug(h):
    h = h.strip().lower()
    h = re.sub(r'[^\w\- ]', '', h)   # GitHub drops punctuation, keeps letters (incl. Cyrillic), digits, - and spaces
    return h.replace(' ', '-')
heads = {slug(m) for m in re.findall(r'^#+ (.+)$', s, re.M)}
for a in re.findall(r'\]\(#([^)]+)\)', s):
    print(('OK ' if a in heads else 'BROKEN ') + a)
EOF
```

Expected: one line, `OK module-1--admissions-open-tasks`.

- [ ] **Step 4: `README.md` — title and intro**

Old (exact):

```markdown
# Докторски студии — систем за запишување (FINKI, UKIM)

Admissions system for third-cycle (doctoral) studies at FINKI, UKIM: from opening a
конкурс through preliminary lists, appeals, the final list, and enrollment.
```

New:

```markdown
# Систем за докторски студии (FINKI, UKIM)

Management system for third-cycle (doctoral) studies at FINKI, UKIM, built as modules.
**Module 1 — admissions** is built: from opening a конкурс through preliminary lists,
appeals, the final list, and enrollment. The next module is not chosen yet.
```

- [ ] **Step 5: `README.md` — add the new note to "Start here"**

Old (exact):

```markdown
| Find which file holds what | [`docs/notes/onboarding.md`](docs/notes/onboarding.md) |
```

New:

```markdown
| Find which file holds what | [`docs/notes/onboarding.md`](docs/notes/onboarding.md) |
| Start a new module | [`docs/notes/adding-a-module.md`](docs/notes/adding-a-module.md) |
```

- [ ] **Step 6: `README.md` — layout block shows module sub-packages**

Old (exact):

```
    model/         JPA entities
    repository/    Spring Data repositories
    service/       operations (+ impl/)
    web/           controllers, one package per area
```

New:

```
    model/         JPA entities — admissions + shared kernel; a new module in model/<module>/
    repository/    Spring Data repositories (new module: repository/<module>/)
    service/       operations (+ impl/)  (new module: service/<module>/)
    web/           controllers, one package per area (new module: web/<module>/)
```

And in the same block, old:

```
    notes/         onboarding index, status machine, open regulatory questions
```

New:

```
    notes/         onboarding index, adding a module, status machine, open regulatory questions
```

- [ ] **Step 7: `onboarding.md` — index the new note**

Old (exact):

```markdown
| `onboarding.md` | This file — the index |
```

New:

```markdown
| `onboarding.md` | This file — the index |
| [`adding-a-module.md`](adding-a-module.md) | Starting module 2: where its code goes, the shared kernel, candidate Правилник chapters, the four decisions to make first |
```

- [ ] **Step 8: `onboarding.md` — "Own your folder" (Review Focus 4)**

Old (exact):

```markdown
`model/`, `repository/` and `service/` stay flat. Too much is shared to split them — `Appeal`
is used by two slices, `Application` by all five, so you'd end up with a `model/shared/`
holding most of it anyway.
```

New:

```markdown
**Within admissions**, `model/`, `repository/` and `service/` stay flat. Too much is shared to
split them — `Appeal` is used by two slices, `Application` by all five, so you'd end up with a
`model/shared/` holding most of it anyway.

**A new module** gets its own sub-package in each layer — `model/<module>/`, `web/<module>/`
and so on. See [`adding-a-module.md`](adding-a-module.md).
```

Run: `grep -n 'stay flat' docs/notes/onboarding.md CLAUDE.md README.md`
Expected: only the onboarding line beginning `**Within admissions**`.

- [ ] **Step 9: `pom.xml` — description**

Replace line 25:

```xml
    <description>Doctoral (third-cycle) admissions system for FINKI, UKIM</description>
```

with:

```xml
    <description>Doctoral (third-cycle) studies management system for FINKI, UKIM</description>
```

- [ ] **Step 10: Run all checks**

Run:

```sh
sh $CLAUDE_JOB_DIR/tmp/linkcheck.sh docs/TASKS.md README.md docs/notes/onboarding.md docs/notes/adding-a-module.md
export JAVA_HOME="$(/usr/libexec/java_home -v 17)" && ./mvnw -q test-compile && echo COMPILE-OK
git diff --name-only main...HEAD -- src/main/java src/main/resources/db src/main/resources/templates reference docs/sources
```

Expected: no BROKEN lines; `COMPILE-OK`; the last command prints nothing.

- [ ] **Step 11: Commit**

```bash
git add docs/TASKS.md README.md docs/notes/onboarding.md pom.xml
git commit -m "Point TASKS, README, onboarding and the pom at a multi-module system

TASKS.md gains a Modules table (admissions built, module 2 not chosen) and
its sections are named as admissions'; README and the pom describe the
doctoral-studies system rather than an admissions system; onboarding
indexes adding-a-module.md and scopes 'stay flat' to admissions."
```
