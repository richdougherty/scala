# Notes for writing the issue (not text to send)

Scala's LLM policy: issues, PRs and discussions "must be 100% human-written"; AI-assisted code is accepted if you understand every line and say how AI was used. These are facts and an outline to write from.

## Where

scala/bug, bug report template: <https://github.com/scala/bug/issues/new/choose>. One issue for both repos; the PRs to scala/scala and scala/scala3 both point at it.

## What's particular about this one

- **It's your own code.** Promise linking is your 2013 change (scala/scala#2674, 2.10.3, which fixed scala/bug#7336). Say so: it lets you state the intent ("each level links to the root, so the loop stays bounded") and argue the fix keeps it.
- **No deadline.** Not a regression, not security.
- **Two symptoms of different strength.** The cycle reproduces in about a second on any release since 2.12 (at least). The chain has only been shown with a forced schedule. Keep them apart in the issue.
- **Neither happens in a correct program by luck alone.** The cycle needs futures that return each other (already a bug); the chain needs a run of lost races. Expect "is this worth fixing?"; see "Why fix it".

## Before you write

- Re-read `linkRootOf`, `Link.promise`/`compressed` and `dispatchOrAddCallbacks` on 2.13.x, until you can draw both interleavings (cycle; leapfrog) without notes.
- Write your own snippet for the cycle: promises `a`, `b`; `o1 = a.future.flatMap(_ => o2)`, `o2 = b.future.flatMap(_ => o1)` (a `lazy val` or a var ties the knot); complete `a` and `b` from two threads at once; loop. Detect the cycle without hanging, e.g. call `o1.isCompleted` on another thread with a timeout. Run it on 2.13.18 and 2.12.x and note rounds, hits, JDK.
- Search scala/bug for duplicates on the day.

## Outline

1. **What goes wrong**, two or three sentences: two threads linking at once can leave a link pointing at a promise that's no longer a root; consequences: a cycle (calls spin) and, in an endless loop on several threads, chains that are never compressed. Affected: every release since 2.10.3 (say which you ran and which you read).
2. **Reproducer (the cycle):** your snippet, how to run it, your numbers; expected (both futures simply never complete) vs actual (`isCompleted` never returns). Say up front the program is already wrong, and the point is a spin instead of a hang.
3. **The race:** `linkRootOf` finds the root, then CASes; nothing re-checks. One short numbered interleaving.
4. **The chain (described, not reproduced):** the `loop()` pattern; what linking promised for it; the leapfrog in three steps. Evidence: a forced schedule shows the chain growing one link per level; a model check shows it unbounded on two threads and bounded with the fix; an unforced stress run doesn't show it. Don't claim anyone hits it in production.
5. **Suggested fix:** after the CAS, walk to the current root; back at yourself, undo; root moved, repoint your link. Cost: one short walk per link. Offer the PRs.
6. **Why fix it:** cheap and local; it restores what linking was designed to give (bounded memory for async loops, no spinning on misuse).
7. **How it was found:** a concurrency testing tool and an AI assistant found it; you reproduced the cycle and wrote the issue yourself.

## Questions to be ready for

- *Can the cycle happen in a correct program?* No: concurrent linking only follows edges the program already has, so a tree stays a tree. It needs futures that return each other.
- *Why undo instead of failing?* Undoing gives the sequential outcome (`this eq p`): the futures never complete, as they would one at a time. Throwing would change behaviour.
- *Can the undo CAS fail?* Only this linker links `this`, and nobody else installs that `Link`, so the expected value is still there. Check it yourself against compression: compression CASes the `Link`'s target, not `this`'s state.
- *Does a relink race with another relink?* Each linker repairs only its own link; a stale chain stays about as long as the number of concurrent linkers.
- *Is a test possible?* The cycle: yes, a bounded stress test (the branches have one). The chain: not without a hook.
- *2.12?* Affected (ran 2.12.20); the fix is for 2.13 and Scala 3. 2.12 is in maintenance; ask whether they want a backport.

## Evidence

`repro/run.sh` (plain Java against the published jar, JDK 25, 300,000 rounds, nothing forced; 2026-11-18). Rounds that ended in a `Link` cycle:

| Build | cycle rounds | `isCompleted()` on one |
|---|---|---|
| 2.13.18 | 74,064 | still spinning after 2 s |
| 2.13.18 + fix | 0 | |
| 2.13.19-M1 | 40,434 | still spinning |
| 2.13.19-M1 + fix | 0 | |
| 3.10.1 | 62,995 | still spinning |
| 3.10.2-RC1 | 44,571 | still spinning |

Earlier runs: 2.12.20 shows the cycle too (about 13% of rounds). The chain: 8 links at depth 8 on 2.13.18 and 2.13.x under a forced schedule, 2 with the fix; unforced runs stay at 3–4 links.

The test in scala/scala's and scala3's builds: see [CHECKS.md](CHECKS.md).

## Already reported?

Searched 2026-11-30 (read-only): no scala/bug issue on a `flatMap` link cycle or `linkRootOf`; no PR touching `linkRootOf` in scala/scala or scala/scala3. Related history: scala/bug#7336 (the 2013 leak), scala/scala#6610 and scala/scala#7663 (later work on the same code).
