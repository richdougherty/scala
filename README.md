# `flatMap` linking race: notes for Rich

This branch is for you, not for maintainers: don't link to it from the issue or the PRs. It holds the fix branches, the checks, the reproducer and notes for writing the issue. Scala's LLM policy wants issues, PRs and commit messages written by you, so nothing here is text to paste. The commit messages on the fix branches are placeholders to rewrite.

## The bug

`DefaultPromise.linkRootOf` (in `scala.concurrent.impl.Promise`, used by `flatMap`, `transformWith`, `recoverWith`) finds the target's root `p`, then CASes a `Link(p)` into its own state. Nothing checks that `p` is still a root at the CAS: another thread can link `p` in between. The sequential code is right; two linkers at once go wrong. It has been there since linking arrived in 2.10.3 (your scala/scala#2674, which fixed scala/bug#7336), through the 2.13 rewrite, and in Scala 3's own copy of the library (scala/scala3 `library/`, since 3.8).

Two symptoms, one fix:

1. **A cycle that spins (shown unforced, often).** Two `flatMap`s whose functions return each other's result can never complete; that's the user's mistake. Run one after the other, the second link sees the cycle (`this eq p`) and stops, and the futures just never complete. Linked at the same moment from two threads, both CASes succeed and the two promises link to each other. `Link.compressed` stops only at callbacks or a result, so every later `onComplete`, `isCompleted`, `value`, `Await`, `tryComplete` or `toString` on either future loops at 100% CPU: the first innocent call (a log line, a health check) hangs a thread.
2. **An unbounded chain (forced only, don't overclaim).** In an endless `def loop() = u.flatMap(_ => loop())` run on two executor threads, the threads can leapfrog so that every link points at the level before, and the newest promise keeps the whole history reachable. Ordinary runs don't show it (unforced chains stay 3–4 links); it needs every level to lose the race in a row. It was shown with a scripted schedule on the real `Promise.scala` (8 links at depth 8 stock, 2 with the fix) and in a TLA+ model. Present it as an argument, not a test.

The fix: after its CAS, the linker walks from `p` to the current root without compressing (`rootAfterLink`). If the walk comes back to `this`, its link closed a cycle, so it CASes its state back to the callbacks it replaced, the same outcome as the sequential `this eq p` case (only this linker can link `this`, so the undo can't lose). Otherwise, if the root has moved on from `p`, it re-points its link at the current root, then moves its callbacks there. Cost: one short walk per link, normally 0 or 1 step.

[issue-notes.md](issue-notes.md) has the evidence, versions and what to say about how it was found.

## Status (2026-11-30)

- Not reported, no issue or PR upstream (scala/bug, scala/scala, scala/scala3 searched).
- Unchanged on scala/scala 2.13.x `15a46484e` and scala/scala3 main `d31cbd6c`.
- It was meant to stack on our fix for the `Future` callbacks regression. Upstream is fixing that one itself (scala/scala#11425, open), so this goes on its own. The two touch different methods of `Promise.scala`; this branch's diff also applies on top of #11425's head.

## Fix branches

| Repo, target | Branch | Commit |
|---|---|---|
| scala/scala `2.13.x` | [`draft/future-link-race-2.13.x`](https://github.com/richdougherty/scala/tree/draft/future-link-race-2.13.x) | `5c0ce7e6e` on `15a46484e` |
| scala/scala3 `main` | [`draft/future-link-race-main`](https://github.com/richdougherty/scala3/tree/draft/future-link-race-main) | `6fd90241` on `d31cbd6c` |

Each branch is one commit (fix + test), authored as you with a Claude co-author trailer. The Scala 3 commit is the 2.13.x change adapted to Scala 3's library style: `[?]` for wildcards, `private` instead of `private[this]`, `DefaultPromise[T] | Null` as `rootAfterLink`'s result type (the library is compiled with explicit nulls), and `(using ExecutionContext.parasitic)` in the test (scala3 compiles tests with `-Werror`, and passing an implicit argument without `using` warns).

The test is `FutureTest.concurrentLinkingMakesNoCycle`. Two threads complete the gates of two `flatMap`s that return each other, at about the same time, round after round. After each round it walks the promise states by hand to look for a `Link` cycle (calling `isCompleted` on a cycle would never return, so the test can't hang on unfixed code). It stops at the first cycle or after 10,000 rounds. There's no test for the chain.

[CHECKS.md](CHECKS.md) has what was run on each branch. [prs.md](prs.md) has notes for the two PRs.

## Decisions for you

1. How to present the chain: as an argument (with the model and the forced run as private evidence) or leave it out and report the cycle alone. The fix is the same either way.
2. Scala 3: two PRs (scala/scala and scala/scala3), linked to each other.
3. 2.12: affected too (the cycle ran on 2.12.20), but there is no 2.12.x branch. 2.12's linking code is different (`link(target.compressedRoot())`), so a backport is a new fix; ask on the issue whether they want one.

## Reproducer

[`repro/run.sh`](repro/run.sh) runs `LinkCycleStress.java` (plain Java, no build) against the published `scala-library`, then for 2.13.x with `repro/fix.diff` compiled into that version's `Promise.scala`. It counts rounds that end in a `Link` cycle and checks that `isCompleted()` on one spins. `MAVEN_REPO=<mirror>` if repo1 rate-limits.

```bash
repro/run.sh 2.13.18
```

```bash
repro/run.sh 3.10.1
```

`repro/` also has `fix.diff`, `test.diff` (from the 2.13.x branch) and `scala3-fix-and-test.diff`.
