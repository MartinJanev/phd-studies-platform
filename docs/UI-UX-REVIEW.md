# UI/UX review of the Doctoral Studies platform

**Scope:** every Thymeleaf template in `src/main/resources/templates/`, the stylesheet `static/css/app.css`, the navigation fragment `templates/fragments.html`, and how roles reach the screens (`config/SecurityConfig.java`, `config/AppUserDetailsService.java`).
**Planned work also covered:** the seminars and annual conferences slice (Slice 8 in `docs/TASKS.md`, `docs/notes/seminars-conferences-summary.md`).
**Date:** 11.12.2026

The document has three parts:

1. **What is wrong** with the current design, grouped by theme and ranked by severity.
2. **How the UI should look**: navigation, dashboards, a design system and page patterns.
3. **The seminar and conference workflows**, designed screen by screen before they are built.

Severity levels: 🔴 **Critical** (blocks or misleads users) · 🟠 **Major** (slows users down or causes mistakes) · 🟡 **Minor** (polish).

---

## 0. Summary: the ten biggest problems

| # | Problem | Severity |
|---|---|---|
| 1 | **The administrator's navbar shows 20+ items at once.** The admin account gets every role's authority, so every role-gated link renders, in no particular order, and wraps onto two or three lines | 🔴 |
| 2 | **The role switcher does not change what you see.** Switching to "Mentor" leaves every other role's links in place. The admin can't tell which role they are acting as, or what that role can do | 🔴 |
| 3 | **There is no dashboard.** After sign-in, every user (student, professor, council, admin) lands on the same static page with one button, "View study programmes". Nobody is told what is waiting for them | 🔴 |
| 4 | **The navigation is organised by role, not by task.** Links like "Review", "Academic review", "Preliminary lists", "Mentors' reports", "Progress reports", "Reports to the council" and "Annual reports" (twice) are siblings with no grouping. New users can't tell them apart | 🟠 |
| 5 | **Statuses are plain text.** `DRAFT`, `SUBMITTED`, `PRELIMINARY_REJECTED` and the rest all look the same, so nothing can be scanned at a glance | 🟠 |
| 6 | **Lists can't be searched, filtered, sorted or paged.** This includes students, applications, calls and queues. It is fine with demo data and unusable with a real intake | 🟠 |
| 7 | **Irreversible legal acts are confirmed with the browser's `confirm()` popup** (15 templates). It is unstyled, can't be translated reliably, and doesn't say what will happen | 🟠 |
| 8 | **Long single-page forms that don't follow the order of the task.** The application detail page is 261 lines of stacked sections, and "Submit" is at the very bottom. The student detail page shows five status-change forms at once, whether or not they apply | 🟠 |
| 9 | **The design system has gaps.** Ten CSS classes used in templates have no styles (`warn`, `meta`, `kv`, `overdue`, `notice-badge`, …). Some buttons have no `.btn` class and render as grey browser defaults. There are no responsive breakpoints at all | 🟠 |
| 10 | **Accessibility is almost absent.** There is no skip link, no `aria-current`, a role `<select>` with no label that submits on change, flash messages that screen readers don't announce, and only one `aria-` attribute in the whole codebase | 🟠 |

---

## 1. Users and what they need

The platform serves very different people. The design has to work for each of them, not only for the people who built it.

| Persona | Role in code | Comes how often | Technical comfort | What they need from the UI |
|---|---|---|---|---|
| **Applicant / candidate** | `CANDIDATE` | A few times per year, during the admission window | Varies; may be a foreign national reading English | A clear step-by-step application, a checklist of what is missing, the current status in plain words, deadlines |
| **Doctoral student** | `CANDIDATE` (after enrolment, through `doctoral_student`) | Several times per semester | Medium to high | "What do I owe this semester?": annual report, seminars, conferences, ECTS progress |
| **Mentor (professor)** | `MENTOR` | Occasionally, in bursts | Medium; little time | A short inbox: consents to give, reports to review, commissions to sit on, documents to sign |
| **Coordinator / programme lead** | `COORDINATOR` | Weekly during busy periods | Medium | Calls, intake queues, schedules, agendas; seeing at a glance what is late |
| **Programme council (Совет)** | `SP_COUNCIL` | At meetings | Medium | Decision queues (eligibility, appeals, lists, commission approvals) with everything needed to decide on one screen |
| **Administrative office (Служба)** | `ADMIN_OFFICE` | Daily in season | Medium; works quickly | Fast tables, search, keyboard-friendly review |
| **Doctoral board (Стручен совет)** | `DOCTORAL_BOARD` | Rarely | Low to medium | Confirm and publish lists; conference representatives |
| **Dean** | `DEAN` | Rarely | Low | Sign contracts; nothing else |
| **System administrator** | `SYSTEM_ADMIN` | Often, for support and demos | High | Act as any role *on purpose*, fix data, see audit trails, without the whole system crammed into one bar |

**Takeaway:** most users come rarely and do one or two things. The UI has to tell each person **what they need to do next**. It must not expect them to remember which of 20 menu items holds it.

---

## 2. What is wrong

### 2.1 Navigation: the administrator's navbar 🔴

**Where:** `templates/fragments.html` (the `nav` fragment) and `config/AppUserDetailsService.java`.

An account with `can_act_as_any_role` is given **every** `ROLE_*` authority (`AppUserDetailsService`, lines 36–42). Every link in the nav is gated with `sec:authorize="hasRole(...)"`, so the administrator sees all of them:

```
Doctoral Studies  Home  Study programmes  Open calls  My applications  Annual reports  Review
MK · EN  [Admin (all roles) ▾]  Calls  Appeals  Academic review  Preliminary lists  My candidates
Progress reports  Reports to the council  Mentors' reports  Students  Enrollment  Admin  Board
[ admin  Sign out ]
```

That is **22–24 interactive items** in one bar (Annual reports appears a second time when acting as coordinator). Specific problems:

| # | Problem | Severity |
|---|---|---|
| N1 | **Too many items.** Common practice keeps top-level navigation to about 5–7 items. The admin bar has three to four times that, and on a typical laptop screen it wraps over several lines | 🔴 |
| N2 | **No grouping.** Admission links (Calls, Review, Academic review, Preliminary lists, Appeals, Board), progress links (Annual reports, Progress reports, Mentors' reports, Reports to the council) and administration links (Students, Enrollment, Admin) are mixed together in the order they were added to the template | 🔴 |
| N3 | **The order is the template's order.** Language links and the role switcher sit **in the middle** of the links (between "Review" and "Calls"), because that is where they happen to be in the HTML | 🟠 |
| N4 | **The role switcher doesn't filter the nav.** Only one link (`/reports`) checks `actingRoleNow`; everything else checks *authorities*, which the admin always holds in full. Switching to "Candidate" still shows "Appeals", "Board" and "Admin" | 🔴 |
| N5 | **Labels that are the same or nearly so.** "Annual reports" (candidate) and "Annual reports" (coordinator); "Review" (administrative) and "Academic review"; "Progress reports", "Reports to the council" and "Mentors' reports". Three different meanings of "report" sit side by side | 🟠 |
| N6 | **"Home" repeats the brand link**, which already goes to `/` | 🟡 |
| N7 | **No active state.** The current page is not highlighted and there is no `aria-current="page"` | 🟠 |
| N8 | **No mobile layout.** The stylesheet has no `@media` query, so on a phone the bar is a wall of wrapped links | 🟠 |
| N9 | **The language switch doesn't show the current language.** "MK · EN" are two equal links | 🟡 |
| N10 | **A second, ad hoc navigation inside Admin.** `admin/*.html` fake a sub-menu with the `.backlink` paragraph ("**Applications** · Calls · Coordinators"). It looks like breadcrumbs, not tabs | 🟡 |

### 2.2 Role switching 🔴

**Where:** `fragments.html` (`roleswitch` form) and `RoleSwitchController.java`.

| # | Problem | Severity |
|---|---|---|
| R1 | The switcher is a bare `<select>` with **no visible label**. Its selected value ("Admin (all roles)") reads like the user's name or a menu, not "you are acting as …" | 🔴 |
| R2 | It **submits on `onchange`**. Keyboard users who arrow through the options switch role on every keypress (a WCAG 3.2.2 failure) | 🟠 |
| R3 | **No persistent indicator** of the acting role. A system admin acting as `SP_COUNCIL` can conclude an eligibility decision (an act with legal effect) without any visual sign of whose authority they are using | 🔴 |
| R4 | After switching, you are redirected to the `Referer` page, which may not make sense for the new role, instead of that role's start page | 🟡 |
| R5 | The option "Admin (all roles)" sits in the same list as real roles, although it is a different kind of thing (no restriction rather than one role) | 🟡 |

### 2.3 Information architecture and the home page 🔴

**Where:** `home.html` (12 lines) and `HomeController.java`.

| # | Problem | Severity |
|---|---|---|
| H1 | **The same home page for everyone.** It holds a heading, one intro sentence and a "View study programmes" button. A mentor with three consents waiting and a council member with eight appeals to decide both see this | 🔴 |
| H2 | **No "my tasks" view anywhere.** Work is spread over separate queues (`/review/queue`, `/council/queue`, `/appeals`, `/mentor/candidates`, `/mentor/progress`, `/council/mentor-reports`, `/enrollment`, `/board/programmes`) and the user must visit each one to learn whether anything is waiting | 🔴 |
| H3 | **No counts on links.** "Appeals" looks the same with 0 or 12 items waiting | 🟠 |
| H4 | **The anonymous home page doesn't sell the programme.** It doesn't show open calls, deadlines, or "how to apply in 4 steps" | 🟠 |
| H5 | **A student is still a "Candidate".** After enrolment the nav still says "My applications", and the annual report lives at `/my/progress` under that same identity. A doctoral student in year 3 is still treated as an applicant | 🟠 |
| H6 | **Detail pages have no breadcrumbs**, only an optional "← Back". 26 of the 36 page templates in subfolders have no `.backlink`; some put it at the top, some at the bottom, and `board/detail.html` has both | 🟡 |

### 2.4 Visual design and the design system 🟠

**Where:** `static/css/app.css`.

What works: a coherent FINKI palette in CSS custom properties, a clean card container, consistent `.btn` variants, a good custom date picker, and a status-history timeline.

What is wrong:

| # | Problem | Severity |
|---|---|---|
| V1 | **Statuses have no visual form.** They are printed as plain text (`#{'status.' + ${a.status}}`). There is no badge or pill, no colour by meaning (draft / waiting / needs action / approved / rejected) and no icon | 🟠 |
| V2 | **Classes used in templates but missing from the stylesheet:** `warn`, `meta` (styled only inside `.timeline`), `kv`, `num`, `overdue`, `notice-badge`, `list-status-badge`, `rules`, `call-section`, `actions-section`. So *overdue* deadlines on the students list, rule *warnings* on subject selection and the *draft* badge on the board look exactly like normal text | 🟠 |
| V3 | **Unstyled buttons.** `annual/student.html` ("Create or open") and `enrollment/detail.html` ("Sign as …", "Confirm enrolment") use `<button>` without `.btn`, so they render as grey OS buttons next to blue FINKI ones | 🟠 |
| V4 | **One width for everything.** `.container` is fixed at `max-width: 960px` for every page, so wide admin tables (calls, applications with an action column) are cramped while forms are too wide to read | 🟡 |
| V5 | **No type scale.** Only `h1` is coloured and `h2`/`h3` use browser defaults, so section hierarchy on long pages (call detail, application detail) is weak | 🟡 |
| V6 | **The only spacing system is `margin-top` on `.btn`.** Buttons inside flex rows get odd vertical offsets (patched case by case with `.btn.small { margin-top: 0 }`, `.modal-actions .btn { margin-top: 0 }`) | 🟡 |
| V7 | **Messages carry meaning by colour only.** `.error`, `.notice`, `.ok` and `.missing` use colour alone, with no icon and no heading | 🟡 |
| V8 | **No empty-state design.** An empty list shows one sentence of grey body text ("No applications.") with no illustration, explanation or next step | 🟡 |
| V9 | **No loading or disabled feedback** on submit buttons. Double-clicking "Submit application" or "Upload" can post twice | 🟡 |

### 2.5 Forms and long pages 🟠

| # | Where | Problem | Severity |
|---|---|---|---|
| F1 | `candidate/application-detail.html` | **One very long page:** status history → prior education table → mentor → required documents → uploaded documents → upload form → add-prior-education form → submit / delete. The *add* form for prior education is far below the table it adds to. **Submit is at the very bottom** with no summary of what is still missing (that only appears as an error *after* a failed submit) | 🔴 |
| F2 | same | **"Delete draft" sits next to "Submit"** at the same size and weight, one click (plus `confirm()`) apart | 🟠 |
| F3 | `students/detail.html` | **Five status forms stacked** (hold, interrupt, resume, extend, end) whether or not they apply to the student's current status. "End studies" (a danger action) is shown with the same weight as "Extend deadline" | 🟠 |
| F4 | `call/detail.html`, `call/programme.html` | **The Macedonian and English texts are separate sections far apart** (`#english`). The person filling them in has to scroll back and forth to translate. Each section also has its own "Save" button, so it's easy to save one and lose the other | 🟠 |
| F5 | `call/detail.html` | The **lifecycle action** ("Advance to …") sits next to editable fields, with no checklist of what must be complete before advancing | 🟠 |
| F6 | `council/eligibility.html` | A good structure (facts → conditions → decision), but the two final buttons "Save assessment" and "Conclude" differ only in colour, and the consequence of concluding is explained only in a `confirm()` popup | 🟠 |
| F7 | `register.html` | Asks for date of birth, citizenship (8 hardcoded countries), document type and number at sign-up, before the user knows if they will apply. There is no password rule shown, no password confirmation, and no "show password" | 🟡 |
| F8 | `login.html` | No "forgot password", no "show password"; the only way to register is a small link below | 🟡 |
| F9 | All forms | **Validation is server-side only, with a single message at the top of the page.** Errors are not placed next to the field they belong to | 🟠 |
| F10 | All forms | **Required fields are not marked consistently.** `.req` exists but most forms rely on the browser's `required` tooltip | 🟡 |

### 2.6 Lists and tables 🟠

| # | Problem | Severity |
|---|---|---|
| T1 | **No search, filter, sort or paging on any list.** A grep across the templates finds no `q`, `search`, `filter`, `sort` or `page` parameter anywhere | 🟠 |
| T2 | **Inconsistent row actions.** Some tables link the code, some have an "Open" button, some (students list) have a plain "Open" text link in an unlabelled last column, and admin tables use icon-only buttons with a `title` only | 🟡 |
| T3 | **Codes instead of names.** The board pages show only the application code (rightly, under Art. 26(3)), but nothing tells the user *why*, so it looks like missing data | 🟡 |
| T4 | **Tables don't adapt to narrow screens:** no horizontal scroll wrapper and no card layout | 🟠 |
| T5 | **The admin applications table offers "force status"** as a free `<select>` of every status, with no explanation of what the override bypasses | 🟠 |

### 2.7 Feedback, confirmation and errors 🟠

| # | Problem | Severity |
|---|---|---|
| C1 | **`window.confirm()` for legal acts** in 15 templates (publish the final list, conclude eligibility, end studies, delete a call, submit an appeal, …). The browser dialog can't be styled, shows the site URL as its title, and can be suppressed by the browser | 🟠 |
| C2 | **Flash messages are placed inconsistently,** sometimes above the `h1`, sometimes below the back link, sometimes after the lead paragraph. They don't fade or close, and they carry no `role="status"`/`role="alert"`, so screen readers don't announce them | 🟡 |
| C3 | **The error page** says "Something went wrong" with a Home button. A 403 caused by the acting role (common for the admin) doesn't say "switch to role X to do this" | 🟡 |

### 2.8 Accessibility (WCAG 2.2 AA) 🟠

| # | Problem | Severity |
|---|---|---|
| A1 | Only **one** `aria-*`/`role` attribute in all templates (`admin/coordinators.html`) | 🟠 |
| A2 | **No skip-to-content link**, so keyboard users tab through 20+ nav items on every page | 🟠 |
| A3 | The role `<select>` has no `<label>` and auto-submits on change (WCAG 3.3.2, 3.2.2) | 🟠 |
| A4 | Icon-only buttons (✎, 🗑) rely on `title`, which screen readers and touch users can't use reliably. They need an `aria-label` or visible text | 🟡 |
| A5 | Meaning is carried by **colour only** in `.ok` / `.missing` / `.error` (WCAG 1.4.1) | 🟡 |
| A6 | The nav is a `<span>` of links, not a `<ul>` inside `<nav aria-label>` | 🟡 |
| A7 | Every page sets `lang="mk"`, even when the user switched to English | 🟡 |

### 2.9 Language and content 🟡

| # | Problem | Severity |
|---|---|---|
| L1 | **Legal language in the interface.** Article numbers ("Art. 24", "Art. 21") and terms such as "U1–U5" appear in user-facing hints. They matter to the council but confuse applicants. Put them in an "ⓘ Legal basis" disclosure | 🟡 |
| L2 | **Mixed vocabulary:** "Board" vs "Стручен совет" vs "Doctoral board"; "Calls" vs "Open calls" vs "конкурс". Pick one term per concept and use it everywhere | 🟡 |
| L3 | **No plain-language explanation of statuses** for candidates ("PRELIMINARY_REJECTED: what does it mean and what can I do?"). The appeal button helps, but it is the only cue | 🟠 |

---

## 3. Recommendations: how the UI should look

### 3.1 Design principles

1. **Task first, not module first.** Each user starts on a page that answers "what do I need to do now?"
2. **One role at a time.** The UI shows only what the *acting* role can do. The administrator chooses a role on purpose and always sees which one is active.
3. **Show status visually.** Every status has one badge style, everywhere.
4. **Progressive disclosure.** Show the next action prominently, keep secondary actions in a "More" menu, and keep legal background behind "ⓘ".
5. **Guide long procedures with steppers.** Applying, submitting a seminar paper and running a conference session are multi-step processes, and the UI should show them that way.
6. **Accessible and responsive by default** (WCAG 2.2 AA, usable at 360 px wide).

### 3.2 A new navigation model

#### 3.2.1 Layout: a slim top bar plus a sidebar

Replace the single overflowing bar with **two zones**:

```
┌──────────────────────────────────────────────────────────────────────────────────────┐
│ ▣ FINKI · Doctoral Studies          🔍 Search…            🔔 3   MK|EN   👤 Ana ▾   │  ← top bar: global only
├──────────────────┬───────────────────────────────────────────────────────────────────┤
│ ⌂ Dashboard      │  Dashboard › Applications › INF-0042                              │  ← breadcrumbs
│                  │                                                                   │
│ ADMISSIONS       │  ┌─────────────────────────────────────────────────────────────┐  │
│  Calls        2  │  │  page content                                               │  │
│  Applications 14 │  │                                                             │  │
│  Appeals       3 │  └─────────────────────────────────────────────────────────────┘  │
│  Ranking lists   │                                                                   │
│                  │                                                                   │
│ DOCTORAL STUDIES │                                                                   │
│  Students        │                                                                   │
│  Seminars & conf.│                                                                   │
│  Annual reports  │                                                                   │
│                  │                                                                   │
│ ─────────────    │                                                                   │
│ ⚙ Administration │                                                                   │
└──────────────────┴───────────────────────────────────────────────────────────────────┘
```

- **Top bar (always the same, 5 items):** brand → dashboard · global search · notifications bell with a count · language toggle showing the active language · user menu.
- **User menu (👤 ▾):** name and **acting role**, "Switch role…" (system admin only), profile, sign out.
- **Sidebar:** links for the *acting role only*, **grouped by area**, each with a count of items waiting. It collapses to icons on narrow laptops and becomes a ☰ drawer on phones.
- **Breadcrumbs** on every page below the dashboard. They replace the ad hoc "← Back" links.

#### 3.2.2 Sidebar contents per role

All 20+ existing routes fit into **three areas**. Each role sees at most 4–7 entries.

| Area | Entry | Route(s) today | Candidate | Student | Mentor | Coord. | Council | Office | Board | Dean |
|---|---|---|---|---|---|---|---|---|---|---|
| — | **Dashboard** | `/` (new content) | ● | ● | ● | ● | ● | ● | ● | ● |
| **Admissions** | Open calls | `/open-calls` | ● | | | | | | | |
| | My application | `/my/applications` | ● | | | | | | | |
| | Calls | `/calls` | | | | ● | ● | | | |
| | Applications | `/review/queue` + `/council/queue` + `/council/decided` (tabs: *Administrative check · Academic check · Decided*) | | | | ● | ● | ● | | |
| | Appeals | `/appeals` | | | | | ● | | | |
| | Ranking lists | `/council/programmes`, `/board/programmes` | | | | | ● | | ● | |
| | My candidates | `/mentor/candidates` | | | ● | | | | | |
| | Enrolment | `/enrollment` | ● | | | ● | | ● | | ● |
| **Doctoral studies** | My studies (overview, ECTS) | new `/my/studies` | | ● | | | | | | |
| | Seminars & conferences | new `/my/activities`, `/activities`, `/commission` | | ● | ● | ● | ● | | ● | |
| | Annual reports | `/my/progress`, `/mentor/progress`, `/reports` | | ● | ● | ● | | | | |
| | Reports to the council | `/mentor/yearly-reports`, `/council/mentor-reports` | | | ● | | ● | | | |
| | Students | `/students` | | | | ● | ● | | | |
| **Public** (top bar / footer) | Study programmes · Open calls · Conference agendas | `/study-programs`, `/open-calls`, `/conferences` | footer | footer | footer | footer | footer | footer | footer | footer |
| **Administration** (system admin only) | Users & coordinators · Calls (data fixes) · Applications (status override) · Audit log · Settings | `/admin/**` | | | | | | | | |

> **Note on "Student" vs "Candidate":** the code has one `CANDIDATE` role. The UI should **show a different menu once a `doctoral_student` row exists**: "My application" moves to an archive, and "My studies", "Seminars & conferences" and "Annual reports" appear. No new role is needed; it is a matter of the menu reading the student's state.

#### 3.2.3 What the administrator sees

This is the fix for the problem you raised. The admin **does not** get the union of every menu.

**Default (acting as System admin):**

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ ▣ Doctoral Studies        🔍 Search users, applications, students…   🔔  MK|EN  👤 admin ▾ │
├───────────────────┬──────────────────────────────────────────────────────────┤
│ ⌂ Overview        │  System overview                                         │
│                   │  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐      │
│ PEOPLE            │  │ 2 calls  │ │ 47 apps  │ │ 31 stud. │ │ 3 appeals│      │
│  Users            │  │ open     │ │ in review│ │ active   │ │ waiting  │      │
│  Coordinators     │  └──────────┘ └──────────┘ └──────────┘ └──────────┘      │
│                   │                                                          │
│ DATA              │  Recent overrides (audit)                                │
│  Calls            │  ─────────────────────────────────────────               │
│  Applications     │  10.12 14:02  INF-0042  ELIGIBLE → SUBMITTED  "demo"     │
│  Students         │  …                                                       │
│                   │                                                          │
│ SYSTEM            │  Act as a role ─────────────────────────────             │
│  Audit log        │  [ Candidate ] [ Mentor ] [ Coordinator ] [ Council ]    │
│  Settings         │  [ Office ] [ Doctoral board ] [ Dean ]                  │
└───────────────────┴──────────────────────────────────────────────────────────┘
```

**After "Act as → Council":**

```
┌──────────────────────────────────────────────────────────────────────────────┐
│ ⚠ You are acting as COUNCIL (Совет). Actions are recorded under this role.   │
│                                                      [ Stop acting as Council ] │  ← sticky amber banner
├──────────────────────────────────────────────────────────────────────────────┤
│ ▣ Doctoral Studies                     🔍          🔔 5   MK|EN   👤 admin · Council ▾ │
├───────────────────┬──────────────────────────────────────────────────────────┤
│ ⌂ Dashboard       │  … exactly the Council's dashboard and sidebar …          │
│ ADMISSIONS        │                                                          │
│  Calls            │                                                          │
│  Applications  8  │                                                          │
│  Appeals       3  │                                                          │
│  Ranking lists    │                                                          │
│ DOCTORAL STUDIES  │                                                          │
│  Seminars & conf. │                                                          │
│  Reports to c.  2 │                                                          │
│  Students         │                                                          │
└───────────────────┴──────────────────────────────────────────────────────────┘
```

Implementation notes:

- Drive the sidebar from **`actingRoleNow`** (already exposed by `GlobalModelAttributes`), **not** from `sec:authorize`, which is always true for the admin. Keep `sec:authorize` as the security backstop on routes. The menu is a usability layer on top of it.
- Put the menu definition in **one place** (a Java `NavigationService` returning `List<NavGroup>` for a role, with counts). That replaces 20 hand-gated `<a>` tags in `fragments.html`, and makes the menu testable.
- Replace the `<select onchange>` with a **"Switch role" dialog** opened from the user menu. It holds radio cards (role name, one-line description of what that role does) and a "Switch" button. After switching, go to **that role's dashboard**.
- Show the **sticky acting-role banner** whenever the admin acts as anything other than System admin.
- Move the admin sub-pages (`/admin/applications`, `/admin/calls`, `/admin/coordinators`) into the **Administration** sidebar group. This matches the "hamburger admin menu" already planned as A42.7c (корисници / содржина / поставки).

### 3.3 Role dashboards ("What needs my attention")

Each dashboard follows one pattern: **1) a task inbox, 2) deadlines, 3) shortcuts.**

**Student (enrolled):**

```
Good morning, Ana                                              Year 2 · Semester III · Informatics
┌─ Needs your attention ───────────────────────────────────────────────────────────────┐
│ 🟠 1st doctoral seminar: the commission requested changes (2 comments)   [Open →]   │
│ 🔵 Annual report 2026/27 due 15.01.2027                                [Start →]   │
└──────────────────────────────────────────────────────────────────────────────────────┘
┌─ My progress (Art. 42 activities) ───────────────────────────── 4 / 18 ECTS ─────────┐
│  ✔ KONF-1     ◐ SEM-1        ○ KONF-2       ○ SEM-2        ○ KONF-3                 │
│  4 ECTS       Under review   needs SEM-1    Sem. V         needs SEM-2              │
└──────────────────────────────────────────────────────────────────────────────────────┘
┌─ Upcoming ─────────────────────┐  ┌─ My mentor ──────────────────┐
│ 20.03  KONF-2 deadline          │  │ prof. d-r Petar Petrov       │
│ 04.04  KONF-2 session, Hall 3   │  │ petar.petrov@finki…  [Mail]  │
└─────────────────────────────────┘  └──────────────────────────────┘
```

**Applicant (no enrolment yet):** a stepper for the application (*Personal data → Prior education → Mentor → Documents → Review & submit*), a checklist of missing items, and the plain-language status with what happens next.

**Mentor:** an inbox listing consents to give, annual reports to review, seminar papers to review, conference sessions to attend and documents to sign, each with a due date; plus a "My doctoral students" card list with each student's progress bar.

**Coordinator:** open calls with counts, submissions to check (activities intake), upcoming events and their readiness ("Agenda not published, 9 days to the session, must publish ≥ 7 days before ⚠").

**Council:** a decision queue (eligibility, appeals, commission approvals, mentors' yearly reports) and the next meeting's agenda, i.e. everything pending.

**Office / Board / Dean:** a single inbox, since these roles do only a few kinds of task.

### 3.4 The design system

Fill the gaps in `app.css` instead of adding one-off classes.

**Tokens to add**

```css
:root {
  /* existing brand tokens stay */
  --success: #15803d;  --success-bg: #e8f5ec;
  --warning: #b45309;  --warning-bg: #fff4e0;
  --danger:  #b00020;  --danger-bg:  #fdecef;
  --info:    var(--brand-2); --info-bg: #e8f1fb;
  --neutral: #475569;  --neutral-bg: #eef2f6;

  --space-1: .25rem; --space-2: .5rem; --space-3: .75rem; --space-4: 1rem; --space-6: 1.5rem; --space-8: 2rem;
  --radius: 8px;
  --fs-xs: .78rem; --fs-sm: .875rem; --fs-md: 1rem; --fs-lg: 1.25rem; --fs-xl: 1.6rem; --fs-2xl: 2rem;
}
```

**Components to add**

| Component | Use | Replaces |
|---|---|---|
| **Status badge** `.badge.badge--{neutral,info,warning,success,danger}` with an icon and text | Every status, everywhere. One mapping file: status → tone (for example DRAFT = neutral, SUBMITTED = info, CHANGES_REQUESTED/RETURNED = warning, ACCEPTED/PASSED/ELIGIBLE = success, REJECTED/NOT_PASSED = danger) | Plain status text; `.ok`, `.missing`, `notice-badge` |
| **Alert** `.alert.alert--{info,success,warning,danger}` with an icon, a title, optional actions and `role="status"`/`"alert"` | Flash messages and inline warnings | `.notice`, `.error`, `warn` |
| **Stepper** | Application, seminar submission, conference lifecycle | — |
| **Card** and **stat tile** | Dashboards | `.stats > span` |
| **Data table** with a toolbar (search, filters, sort headers, paging, density) and a mobile card layout | Every list | Bare `<table>` |
| **Description list** `.kv` | Key/value details | The undefined `.kv` |
| **Action bar** (sticky footer on long forms: primary right, secondary left, destructive under a "More ▾" menu) | Application detail, call detail, eligibility | Buttons scattered at the end of the page |
| **Confirm dialog** (a `<dialog>` that names the act, its consequence, whether it can be undone, and for legal acts an optional reason field) | Everything that uses `confirm()` today | `window.confirm()` |
| **Empty state** (icon, one sentence, primary action) | Every list | "No applications." |
| **Progress tracker** (5 nodes) | Art. 42 activities | — |
| **Bilingual field** (MK and EN side by side on desktop, tabs on mobile, one Save) | Call and programme texts | Separate `#english` sections |

**Layout widths:** `.container--narrow` (forms, 640 px), `.container` (detail, 960 px), `.container--wide` (tables and dashboards, 1280 px).

### 3.5 Page patterns

| Pattern | Structure | Apply to |
|---|---|---|
| **List** | Title + primary action → filter bar (search, status chips, programme, year) → table → paging. Rows link on the main column; secondary actions sit under "⋯" | Every queue and list |
| **Detail with actions** | Header (title, status badge, key facts) → **"Next step" panel** (the one action this role can take now) → tabs or sections → history timeline | Application, student, call, submission |
| **Wizard / stepper** | One step per screen, Save & continue, a summary step that lists anything missing before Submit | Candidate application; seminar and conference submission |
| **Review / decide** | Two columns: evidence on the left, decision panel on the right (sticky). Separate "Save draft" and "Conclude", the latter with a confirm dialog | Eligibility, appeals, seminar review, conference evaluation |
| **State-aware actions** | Show only the transitions allowed from the current status (they already exist as rows in `allowed_transition`). Group them in an "Actions ▾" menu with danger items at the end | `students/detail.html` (hold / interrupt / resume / extend / end), `call/detail.html` |

### 3.6 Fixes for specific screens (quick wins)

| Screen | Change |
|---|---|
| `candidate/application-detail.html` | Split into a 5-step stepper. Show a **live checklist** ("✔ Prior education · ✖ 2 documents missing · ✔ Mentor chosen") above a disabled Submit button that explains why it is disabled. Move "Delete draft" into "More ▾" |
| `students/detail.html` | Summary header (status badge, deadline, programme, mentor) + one "Change status ▾" menu that opens the form for the chosen action in a dialog. History goes into a tab |
| `call/detail.html` | Tabs: *Overview · Schedule · Texts (MK/EN side by side) · Programmes · History*. A **readiness checklist** before "Advance to …" |
| `council/eligibility.html` | Keep the content but make the decision column sticky on the right. Put the consequence of "Conclude" in a confirm dialog with a summary of the chosen outcomes |
| `board/detail.html` | Tabs for *Preliminary / Final*; a note "Codes only, by Art. 26(3)" over the code-only tables; publishing through a confirm dialog |
| `admin/applications.html` | Rename "force status" to **"Override status (bypasses the rules)"**, open it in a dialog with a required reason, and show the audit entry afterwards |
| `annual/student.html`, `enrollment/detail.html` | Add `.btn` to the bare buttons |
| `app.css` | Define every undefined class (`warn`, `meta`, `kv`, `num`, `overdue`, `notice-badge`, `list-status-badge`, `rules`, `call-section`, `actions-section`) or remove them from the templates |
| `fragments.html` | Skip link, `<nav aria-label>` with a `<ul>`, `aria-current`, a labelled role control, `th:lang` from `#locale` |
| `login.html` / `register.html` | A show-password toggle, password rules, and a two-step registration (account first, personal and identity data when starting an application) |

### 3.7 Accessibility and responsiveness checklist

- [ ] A skip link to `<main id="content">` on every page
- [ ] `aria-current="page"` on the active sidebar item
- [ ] A visible focus ring on every interactive element (already partial)
- [ ] No auto-submitting controls; every control has a `<label>`
- [ ] Status shown by **icon and text**, never by colour alone
- [ ] Flash messages with `role="status"` (success) or `role="alert"` (error)
- [ ] Icon buttons with an `aria-label`
- [ ] `<html th:lang="${#locale.language}">`
- [ ] Breakpoints: ≥1280 sidebar expanded · 768–1279 sidebar collapsed to icons · <768 drawer and tables as cards
- [ ] Touch targets ≥ 44 × 44 px on mobile
- [ ] Contrast of white text on `--accent` orange checked (≥ 4.5 : 1)

---

## 4. Seminars and annual conferences: the UI for the new workflows

The design covers the three workflows from the diagrams (A.1 applying to a conference, A.2 holding a conference, A.3 applying to and reviewing a seminar) and the statuses proposed in `docs/TASKS.md` (A42.1b, A42.2a). Status names are still a proposal there; the screens below use them and should follow whatever is confirmed.

### 4.1 Where it lives in the navigation

| Role | Sidebar entry | Landing page | Sub-pages |
|---|---|---|---|
| Student | **Doctoral studies › Seminars & conferences** | `/my/activities`: progress tracker + current obligation | Submission detail, submit / correct wizard, comments, printable documents |
| Mentor | **Doctoral studies › Seminars & conferences** | `/commission`: *My review tasks* + *My students' activities* | Seminar review, propose a commission, conference session |
| Coordinator / programme lead | **Doctoral studies › Seminars & conferences** | `/activities`: events board | Event detail (intake, agenda, O12, commissions), definitions (read-only) |
| Council | **Doctoral studies › Seminars & conferences** | `/activities/approvals`: commissions to approve | Commission detail |
| Doctoral board | **Doctoral studies › Conferences** | Events with a representative to name; sessions to attend | Conference session |
| Public | Footer **Conference agendas** | `/conferences` | Agenda detail |

### 4.2 Status vocabulary and badge tones

**Event** (`activity_event`): DRAFT ⚪ → OPEN 🔵 → CLOSED ⚪ → SCHEDULED 🔵 → PUBLISHED 🟢 → HELD 🟢 → ARCHIVED ⚪

**Seminar submission:**

| Status | Badge | What the student reads | Who acts next |
|---|---|---|---|
| DRAFT | ⚪ Draft | "Not sent yet" | Student |
| SUBMITTED | 🔵 Submitted | "The coordinator is checking your application" | Coordinator |
| RETURNED | 🟠 Returned | "Please correct: *{reason}*" | Student |
| ACCEPTED | 🔵 Accepted | "Waiting for the review commission to be appointed" | Mentor / Council |
| UNDER_REVIEW | 🔵 Under review | "The commission is reviewing version *n*" | Commission |
| CHANGES_REQUESTED | 🟠 Changes requested | "*k* comments to address" | Student |
| REVIEWED | 🟢 Reviewed | "All 3 members signed, waiting for the coordinator's validation" | Coordinator |
| PASSED | 🟢 Passed · 3 ECTS | "Done. This paper can now be presented at KONF-*n*" | — |
| WITHDRAWN | ⚪ Withdrawn | "You withdrew this submission" | — |

**Conference submission:** DRAFT → SUBMITTED ⇄ RETURNED → ACCEPTED → PASSED 🟢 (ОСВОЕНИ ЕКТС) / NOT_PASSED 🔴 (НЕОСВОЕНИ ЕКТС, "you may apply to a later conference").

### 4.3 Student: the progress tracker (`/my/activities`)

```
Seminars & annual conferences                                         4 of 18 ECTS
──────────────────────────────────────────────────────────────────────────────────────
 Year 1                 Year 2                               Year 3
 Sem. II                Sem. III          Sem. IV            Sem. V          Sem. VI
 ┌───────────┐          ┌───────────┐     ┌───────────┐      ┌───────────┐   ┌───────────┐
 │ ✔ KONF-1  │ ───────▶ │ ◐ SEM-1   │ ──▶ │ 🔒 KONF-2 │      │ ○ SEM-2   │─▶ │ 🔒 KONF-3 │
 │ 4 ECTS    │          │ Changes   │     │ needs a   │      │ >10 pages │   │ needs a   │
 │ Passed    │          │ requested │     │ reviewed  │      │           │   │ reviewed  │
 │ 12.06.26  │          │ [Open]    │     │ SEM-1     │      │           │   │ SEM-2     │
 └───────────┘          └───────────┘     └───────────┘      └───────────┘   └───────────┘
 ⓘ Why locked? KONF-2 presents your reviewed SEM-1 paper (Art. 42). It unlocks when SEM-1 is reviewed.

 ┌─ Open now ──────────────────────────────────────────────────────────────────────────┐
 │ 1st doctoral seminar · winter 2026/27 · deadline 15.01.2027 (in 35 days)          │
 │ Your submission: v2 · Changes requested by 2 of 3 members         [Continue →]    │
 └────────────────────────────────────────────────────────────────────────────────────┘
```

- **The locked state is explained** where it is shown (dependency D6/D11), instead of a refusal after the student submits.
- The **announcement banner** (A42.1e) appears on the student's and the mentor's dashboard while an event is OPEN: "KONF-1 applications are open until 20.03. [Apply]".

### 4.4 Workflow A.1: applying to an annual conference

```mermaid
sequenceDiagram
    actor C as Coordinator / programme lead
    actor S as Student
    actor B as Doctoral school (Board)
    C->>C: Create event (DRAFT) · set deadline
    C->>S: Open event (OPEN) → banner to students + mentors
    S->>S: Wizard: O11-ГК + paper + presentation
    S->>C: Submit (SUBMITTED)
    alt documents have problems
        C-->>S: Return with reason (RETURNED)
        S->>C: Correct and resubmit
    else documents are fine
        C->>C: Accept (ACCEPTED)
    end
    C->>C: Deadline passes → Close (CLOSED)
    C->>B: Print / send O12 (list of registered students)
    B-->>C: Date + representative
    C->>C: Record them (SCHEDULED) · order the agenda · set commissions
    C->>C: Publish agenda ≥ 7 days before (PUBLISHED)
```

**Screen A1-S: student submission wizard** (`/my/activities/{event}/apply`)

```
Apply: 2nd annual conference (KONF-2) · deadline 20.03.2027
 ① Application form ─── ② Paper ─── ③ Presentation ─── ④ Review & submit

 ② Paper
 ┌─────────────────────────────────────────────────────────────────────────┐
 │ For KONF-2 you present your reviewed SEM-1 paper.                       │
 │ ◉ "Graph neural networks for…" · SEM-1 · Passed 12.02.2027 (v3, PDF)    │  ← preselected, read-only
 │ No new paper is needed.                                                  │
 └─────────────────────────────────────────────────────────────────────────┘
                                         [ ← Back ]  [ Save draft ]  [ Continue → ]
```

For KONF-1 the step instead asks for a **short paper reviewing current literature** (no minimum length) and says so. Step ④ shows a summary, a checklist and the deadline, then **Submit**. After that the page becomes the submission detail, with a timeline and, if returned, the coordinator's reason in a 🟠 alert with "Correct and resubmit".

**Screen A1-C: coordinator event detail** (`/activities/events/{id}`), with tabs that follow the lifecycle:

```
KONF-2 · Spring 2027 · Informatics                                    🟢 PUBLISHED
──────────────────────────────────────────────────────────────────────────────────
 DRAFT ─ OPEN ─ CLOSED ─ SCHEDULED ─ ● PUBLISHED ─ HELD ─ ARCHIVED                 ← lifecycle stepper
 Next step: Mark as held (after the session)                         [ Mark held ]

 [ Submissions 12 ] [ Agenda ] [ Commissions ] [ O12 ] [ Details ] [ History ]

 Submissions                                       🔍 search   Status: All ▾
 ┌───┬────────────────┬──────────────────────────────┬──────────────┬───────────────┐
 │ # │ Student        │ Paper                        │ Status       │               │
 ├───┼────────────────┼──────────────────────────────┼──────────────┼───────────────┤
 │ 1 │ Ana Stojanova  │ Graph neural networks for…   │ 🔵 Accepted  │ View          │
 │ 2 │ Marko Iliev    │ —                            │ 🔵 Submitted │ Check →       │
 │ 3 │ Elena Ristova  │ Federated learning…          │ 🟠 Returned  │ View          │
 └───┴────────────────┴──────────────────────────────┴──────────────┴───────────────┘
```

- **Check → opens a side panel** with the documents (inline PDF preview) and two buttons: **Accept** and **Return with reason** (a required text field).
- **Agenda tab:** drag-to-reorder the accepted submissions (keyboard alternative: ↑/↓ buttons). It shows date, venue and the time slot each candidate gets (~10 min + discussion).
- **Readiness checklist** before *Publish*: date and venue set · representative named · every candidate has a complete commission · agenda ordered · **at least 7 days before `held_on`** (when that would fail, the button is disabled with "Publish by 28.03 at the latest").
- **O12 tab:** a print-ready list (print CSS) with a "Print / save as PDF" button.

### 4.5 Workflow A.2: holding the conference (session mode)

A focused, full-screen view for the commission during the event, designed for a laptop next to the projector.

```mermaid
flowchart LR
    A[Call next candidate] --> B[~10 min presentation]
    B --> C[Discussion]
    C --> D{Evaluation}
    D -- passed --> E[Записник: ОСВОЕНИ ЕКТС]
    D -- not passed --> F[Записник: НЕОСВОЕНИ ЕКТС]
    E --> G{More candidates?}
    F --> G
    G -- yes --> A
    G -- no --> H[Event → HELD]
```

**Screen A2: `/commission/sessions/{event}`**

```
KONF-2 · 04.04.2027 · Hall 3                               Candidate 2 of 9   ⏱ 07:42
┌─ Agenda ──────────────┐ ┌──────────────────────────────────────────────────────────┐
│ ✔ 1 Ana Stojanova     │ │ Marko Iliev · "Explainable models for…"                  │
│ ▶ 2 Marko Iliev       │ │ Mentor: prof. Petrov                                     │
│ ○ 3 Elena Ristova     │ │ [ Open paper ] [ Open presentation ]                     │
│ ○ 4 …                 │ │                                                          │
│                       │ │ Phase:  ○ Presentation  ● Discussion  ○ Evaluation       │
│                       │ │                                                          │
│                       │ │ Outcome                                                  │
│                       │ │  ( ) Passed: ОСВОЕНИ 4 ECTS                              │
│                       │ │  ( ) Not passed: НЕОСВОЕНИ ЕКТС                          │
│                       │ │ Notes for the записник  [__________________________]    │
│                       │ │                                                          │
│                       │ │ Signatures  ✔ Board representative  ✔ Coordinator        │
│                       │ │             ○ Mentor (prof. Petrov)   [ Sign ]          │
│                       │ │                                [ Save & next candidate → ] │
└───────────────────────┘ └──────────────────────────────────────────────────────────┘
```

- The timer is advisory only (presentation minutes come from `activity_definition`, not hardcoded).
- **Each member signs from their own account.** The session screen shows live who has signed. The outcome is final only with all 3 signatures.
- "Finish session → Mark held" is enabled once every agenda entry has an outcome.
- A printable **записник** per candidate (ОСВОЕНИ / НЕОСВОЕНИ ЕКТС, 3 signatures) is linked from the agenda and filed to the student's record.

### 4.6 Workflow A.3: seminar application and review

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> SUBMITTED: student submits O9-ПДС + paper
    SUBMITTED --> RETURNED: coordinator returns (reason)
    RETURNED --> SUBMITTED: student resubmits
    SUBMITTED --> ACCEPTED: coordinator accepts
    ACCEPTED --> UNDER_REVIEW: Council approves the 3-member commission
    UNDER_REVIEW --> CHANGES_REQUESTED: a member requests changes
    CHANGES_REQUESTED --> UNDER_REVIEW: student uploads new version (signatures reset)
    UNDER_REVIEW --> REVIEWED: all 3 sign the latest version
    REVIEWED --> PASSED: coordinator validates (faculty practice)
    PASSED --> [*]
```

**Screen A3-S1: student submission wizard** (`/my/activities/{event}/apply`)

```
Apply: 1st doctoral seminar (SEM-1) · deadline 15.01.2027
 ① O9-ПДС form ─── ② Paper ─── ③ Review & submit

 ② Paper
   Title  [ Graph neural networks for…                            ]
   File   [ seminar-v1.pdf  ✔ 7 pages ]        Requirement: more than 5 pages  ✔
   ⓘ Follow guideline O10-СТ (layout and content).   [ Download O10-СТ ]
   ⓘ The content must relate to your doctoral project proposal.
```

- **Check the page count on upload** and show it inline (✔/✖ against `min_pages` from the definition), so the student doesn't find out after submitting.

**Screen A3-M: mentor proposes the commission, Council approves** (`/activities/submissions/{id}/commission`)

```
Review commission for Ana Stojanova · SEM-1                         🟠 Waiting for approval
 Member 1  prof. d-r Petar Petrov (mentor)                  ✔ required: the mentor
 Member 2  [ Search professor… ▾ ]   narrower field: Machine learning
 Member 3  [ Search professor… ▾ ]
 ⚠ "As a rule" the other two members come from the narrower scientific field.     ← warning, not a block
                                                        [ Propose to the Council ]
--- Council view ---
                                     [ Return to proposer (reason) ]  [ Approve commission ]
```

- Conference commissions use the same component but with **fixed slots**: *Board representative* (from the school's reply) · *Programme lead / co-lead* · *Mentor (auto-filled per candidate)*. All three slots are required and labelled with their rule.

**Screen A3-R: commission review** (`/commission/reviews/{submission}`), two columns:

```
SEM-1 · Ana Stojanova · "Graph neural networks for…"          🔵 Under review · v2
┌────────────────────────────────────────────┐ ┌─────────────────────────────────────┐
│  [ PDF viewer: seminar-v2.pdf ]            │ │ Versions  v1 (10.01) · ● v2 (22.01) │
│                                            │ │ [ Compare with v1 ]                 │
│                                            │ │                                     │
│                                            │ │ Comments on v2                      │
│                                            │ │ prof. Petrov: "Section 3 needs …"   │
│                                            │ │ prof. Nikolova: ✔ no further notes  │
│                                            │ │ You:  [ add a comment …         ]   │
│                                            │ │                                     │
│                                            │ │ Signatures on v2                    │
│                                            │ │ ✔ Nikolova  ○ Petrov  ○ You         │
│                                            │ │                                     │
│                                            │ │ [ Request changes ]  [ Sign review ]│
└────────────────────────────────────────────┘ └─────────────────────────────────────┘
```

- Comments are **tied to a version**. A new upload shows a 🟠 notice "New version, all signatures were reset" (A42.4a).
- There is **no "reject" button**, because the sources define no negative outcome (#11). The only paths are *request changes* or *sign*.

**Screen A3-S2: student correction loop**

The submission detail shows each member's comments grouped by member, a checklist for the student to tick off ("addressed"), and **Upload corrected version** (it becomes v3 and goes back to UNDER_REVIEW). The timeline shows every version and every round.

**Screen A3-C: coordinator validation.** A REVIEWED submission appears in the coordinator's inbox: "3 signatures ✔ · validate". It opens the printable **рецензија / seminar записник** with a **Validate** button (REVIEWED → PASSED), confirmed in a dialog.

### 4.7 Notifications for these workflows

The bell (in-app) is always on. E-mail is added later once E1–E8 in `seminars-conferences-tasks.md` are agreed.

| Trigger | Who | Message |
|---|---|---|
| Event OPEN | Students who owe the activity + their mentors | "KONF-2 applications are open until 20.03" |
| Submission RETURNED | Student | "Your KONF-2 application was returned: *{reason}*" |
| Commission proposed | Council | "A seminar commission waits for approval" |
| Commission approved | 3 members + student | "You are on the review commission for…" / "Your seminar is under review" |
| CHANGES_REQUESTED | Student | "Prof. X requested changes on v2" |
| New version uploaded | Commission | "v3 uploaded, your signature was reset" |
| REVIEWED | Coordinator | "Ready to validate" |
| Agenda published | Participants + commission | "KONF-2 on 04.04, Hall 3, you are 3rd" |
| Outcome recorded | Student | "KONF-2: ОСВОЕНИ 4 ECTS" |
| Publication deadline near | Coordinator | "Publish the KONF-2 agenda by 28.03 (7-day rule)" |

### 4.8 Printables

O12, the conference записник and the рецензија / seminar записник each get a **print stylesheet** (`@media print`): no nav, the FINKI header, page-break rules, signature lines with name, date and the ✔ e-signature state. A "Print / Save as PDF" button on the page.

### 4.9 Open questions that change the UI

| Question (`open-regulatory-questions.md`) | What depends on it in the UI |
|---|---|
| #4 Is раководител the same as координатор? | Who sees the `/activities` events board and which commission slot they fill |
| #9 Who forms and approves the seminar commission? | Whether the mentor or the Council sees "Propose", and which council sees "Approve" |
| #10 The индекс signature | An extra step after PASSED; leave space in the stepper |
| #11 What happens after a negative outcome? | Today: no reject button on seminars; "apply to a later event" on a NOT_PASSED conference |
| Seminar записник vs рецензија: one document or two | One or two printables in A3-C |
| A42.1b Does a seminar event need SCHEDULED / PUBLISHED? | Whether the seminar event stepper shows those two nodes |

---

## 5. Suggested order of work

| Phase | Work | Effort | Fixes |
|---|---|---|---|
| **1. Navigation (highest impact)** | `NavigationService` driven by the acting role; sidebar + top bar; user menu; role switch dialog; acting-role banner; skip link and ARIA in `fragments.html` | M | N1–N10, R1–R5, A2, A3, A6 |
| **2. Design system basics** | Tokens; badge, alert, card, empty state and confirm-dialog components; define or remove the undefined classes; `.btn` on the bare buttons; breakpoints | M | V1–V9, C1, C2, A5 |
| **3. Dashboards** | One dashboard per role with a task inbox and counts; a student/candidate split in the menu | M | H1–H5 |
| **4. Lists** | A table toolbar (search, filter, sort, paging) as one reusable fragment, starting with Applications and Students | M | T1–T5 |
| **5. Long forms** | Application stepper; state-aware student actions; tabs and bilingual fields on the call pages | L | F1–F6, F9 |
| **6. Seminars & conferences** | Build the screens in §4 together with the Slice 8 tasks (A42.1d → A42.5c), **using the components from phases 1–2 from the start** | L | — |
| **7. Polish** | Login and registration; the error page with a role hint; print CSS; language and legal-text cleanup | S | F7, F8, C3, L1–L3, A7 |

> **Advice:** do phases 1 and 2 **before** Slice 8 screens are written. Otherwise six to eight new seminar/conference screens get built on the current patterns (plain-text statuses, `confirm()`, stacked forms) and then have to be redone.

---

## Appendix: evidence

| Finding | File / line |
|---|---|
| Every nav link is gated by `sec:authorize`, and language links and the role switcher sit in the middle | `templates/fragments.html` (the `nav` fragment) |
| The admin gets every role's authority | `config/AppUserDetailsService.java`, the `authorities` assignment |
| Only `/reports` reads `actingRoleNow` | `templates/fragments.html`, the `nav.coordinatorReports` link |
| The role `<select>` submits on change | `templates/fragments.html`, `form.roleswitch` |
| Static home page | `templates/home.html`, `web/common/HomeController.java` |
| No `@media` rules; fixed 960 px container | `static/css/app.css` (`.container`) |
| Undefined classes `warn`, `meta`, `kv`, `num`, `overdue`, `notice-badge`, `list-status-badge`, `rules`, `call-section`, `actions-section` | Grep of `class=` in templates vs selectors in `app.css` |
| `<button>` without `.btn` | `templates/annual/student.html`, `templates/enrollment/detail.html` |
| `window.confirm()` in 15 templates | `admin/applications`, `appeals/decide`, `board/detail`, `call/detail`, `call/list`, `call/mentors`, `candidate/appeal`, `candidate/application-detail`, `candidate/applications`, `council/eligibility`, `council/preliminary`, `enrollment/detail`, `mentor/yearly-reports`, `review/detail`, `students/detail` |
| No search, filter, sort or paging parameters | Grep of `name="(q|search|filter|page|sort)"` in templates: no matches |
| One `aria-`/`role` attribute in all templates | `templates/admin/coordinators.html` |
| Five stacked status forms | `templates/students/detail.html` |
| MK and EN text sections separated | `templates/call/detail.html` (`#english`), `templates/call/programme.html` |
| Admin sub-navigation built from `.backlink` | `templates/admin/applications.html`, `admin/calls.html`, `admin/coordinators.html` |
