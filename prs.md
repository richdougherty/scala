# Notes for the PRs (not text to send)

Two PRs, one per repo, from the branches in [README.md](README.md). Write the titles, descriptions and commit messages yourself (Scala's LLM policy); the commit messages on the branches are placeholders.

## scala/scala, base `2.13.x`

- Branch: `draft/future-link-race-2.13.x` in richdougherty/scala.
- Files: `src/library/scala/concurrent/impl/Promise.scala`, `test/junit/scala/concurrent/FutureTest.scala`.
- Say: `Fixes scala/bug#NNNN`; that the test is a bounded stress test for the cycle and that there is no test for the chain (and why); how LLM tools were used and checked (the repo's PR template asks).
- If scala/scala#11425 merges first, rebase: it changes `unregisterCallback`/`removeCallback` in the same file, not `linkRootOf`. The fix diff applies on its head (checked 2026-11-30); a new test next to ours in `FutureTest` may conflict textually.
- Link the scala3 PR.

## scala/scala3, base `main`

- Branch: `draft/future-link-race-main` in richdougherty/scala3.
- Files: `library/src/scala/concurrent/impl/Promise.scala`, `library/test/scala/concurrent/FutureTest.scala`.
- The same change in Scala 3 syntax (see README). Link the scala/scala PR.
- scala3's CI for the library: `scala-library-nonbootstrapped/test`, `scala-library-bootstrapped/test` and `scala-library-nonbootstrapped/mimaReportBinaryIssues`.

## Placeholder commit message (on the branches; rewrite it)

```text
Re-check the root after linking a promise

When flatMap's result is linked to the future its function returned,
linkRootOf finds that future's root and then links to it with a
compare-and-set. Another thread can link the root in between. If the
two flatMaps return each other's futures, both links succeed and the
promises form a cycle: isCompleted, onComplete and toString on either
future then loop forever. In a flatMap loop run by several threads, the
link can also point at a stale root and keep a growing chain reachable.

After linking, follow the links from the root seen before. If they lead
back to this promise, undo the link, as for a direct self-link.
Otherwise point the link at the current root.
```

## Rewriting the branches

When you replace the placeholder messages (or squash review follow-ups, if a maintainer asks), keep the old head as `backup/<date>/<branch>` before force-pushing.
