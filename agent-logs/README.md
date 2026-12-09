# How AI agents built Greenlight

Greenlight was built by Thatched with Claude Code agents working to a written plan (`PLAN.md` in the build folder), one milestone at a time. Each milestone had a builder agent, then a separate judge agent that re-ran the tests on the emulator and wrote a verdict. A milestone was accepted only on a judge PASS. Failed rounds were fixed and re-judged; the first line of each milestone verdict is below.

| Milestone | What it added | Verdict first line |
|---|---|---|
| M1 | Spatial scene, part picking, measure | `M1: PASS` |
| M2 | Gallery, model loading, brand tokens | `M2: FAIL T2` (round recorded; fixed in later rounds) |
| M3 | Section plane, explode | `M3: FAIL T2 owner-clip-hover` (round recorded; fixed in later rounds) |
| M4 | Review defect asset, notes, GitHub export | `M4: PASS` |
| M5 | Live AI review cards, Keep, no-leak check | `M5: PASS` (round 4) |

The M2 and M3 lines are the verdict files as saved at the time of that round, not the final state. The full verdict, report and judge files per milestone are kept in the development evidence folders (`evidence/M1` to `evidence/M5`), which are not part of this repository snapshot.

What the agents did: planned the work and the tests first, built in small steps, ran a unit suite and emulator scripts (`tools/`), and checked every export for AI findings the human had not kept (10 of 10 live runs clean). A secret scan of tracked files found no key.

No keys, tokens or personal data are in this folder.
