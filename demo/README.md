# Course demo

Everything used to present the system for the databases course. The demo's argument is
that **the rules live in the database**: it ends in a terminal, with the app switched off,
showing the database refusing illegal changes on its own.

## Read in this order

| File | When | What |
|---|---|---|
| [`BRIEFING.txt`](BRIEFING.txt) | The night before | Why the demo is shaped the way it is, so you can improvise |
| [`RUNBOOK.txt`](RUNBOOK.txt) | On the day | Setup checklist, then the demo step by step with timings |
| [`demo-runbook.html`](demo-runbook.html) | On the day | The same runbook as a page to keep open in a browser |
| [`WHO-SHOWS-WHAT.txt`](WHO-SHOWS-WHAT.txt) | For questions | Which login demonstrates which database guard |
| [`DB-CHEATSHEET.txt`](DB-CHEATSHEET.txt) | For questions | Poking around the database with `psql` |

## SQL

Run from the repo root against the `phd-db` container, e.g.
`docker exec -i phd-db psql -U phd -d phd < demo/sql/demo-reset.sql`.

| File | What |
|---|---|
| [`sql/demo-reset.sql`](sql/demo-reset.sql) | Puts the database into the known demo state. Safe to re-run any time |
| [`sql/new-call.sql`](sql/new-call.sql) | Creates a DRAFT конкурс that is ready to publish live |
| [`sql/inspect.sql`](sql/inspect.sql) | Dumps the whole demo state in one go |

**Ports differ from the normal dev setup.** The demo runs the app on **8090** and the
database on **5544**, not 8080 / 5432 — see the start of `RUNBOOK.txt`. All demo accounts
use the password `lozinka`.
