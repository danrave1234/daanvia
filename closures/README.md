# Road closures

`closures.json` is Daanvia's own list of closed roads and roadworks, for what OpenStreetMap doesn't have yet. The app
downloads it from this file on the `main` branch, at most every 6 hours, and keeps it for riding without signal. Nothing
about the rider is sent. A pushed change reaches phones the next time they open Daanvia with signal.

Each entry:

| Field | Meaning |
| --- | --- |
| `name` | What the rider sees, with the town: "Piyo Bridge, Tabogon" |
| `lat`, `lon` | A point **on the road itself**, on the closed bridge or stretch, not at a junction: the router closes the road nearest to it |
| `status` | `closed`: routes keep off it, unless there is no other way. `works`: passable; the route card only warns |
| `until` | The last day it counts, `YYYY-MM-DD`. Required, so nobody is sent around a road that reopened long ago. Look at it again before it runs out |
| `source` | Who said so and when |

Good sources: riders, DPWH road situation reports, provincial engineering offices and local news. Use `closed` only on a
recent, first-hand or official report. `python tools/check_closures.py` checks the file; GitHub runs it on every push.
