# Notes for the PRs (not text to send)

Two PRs, one per repo, from the branches in [README.md](README.md). Write the titles, descriptions and commit messages yourself (Scala's LLM policy); the commit messages on the branches are placeholders.

## scala/scala, base `2.13.x`

- Branch: `draft/triemap-clear-runs-twice-field-updater-2.13.x` (B) or `draft/triemap-clear-runs-twice-2.13.x` (A), in richdougherty/scala.
- Files: `src/library/scala/collection/concurrent/TrieMap.scala` (+ `RDCSS_DescriptorBase.java` for B), `test/junit/scala/collection/concurrent/TrieMapTest.scala`.
- Say: `Fixes scala/bug#NNNN`; that the test is a bounded stress test (and why: no hook to force the interleaving); that MiMa is clean; how LLM tools were used and checked (the repo's PR template asks).
- Link the scala3 PR.

## scala/scala3, base `main`

- Branch: `draft/triemap-clear-runs-twice-field-updater-main` (B) or `draft/triemap-clear-runs-twice-main` (A), in richdougherty/scala3.
- Files: `library/src/scala/collection/concurrent/TrieMap.scala` (+ `RDCSS_DescriptorBase.java` for B), `library/test/scala/collection/concurrent/TrieMapTest.scala`.
- Same change as the 2.13.x one. Say so, and link the scala/scala PR.
- scala3's CI for the library: `scala-library-nonbootstrapped/test`, `scala-library-bootstrapped/test` and `scala-library-nonbootstrapped/mimaReportBinaryIssues`.

## Placeholder commit message (on the branches; rewrite it)

```text
Decide a TrieMap root swap once, so clear() can't run twice

clear() swaps the root with RDCSS: it puts a descriptor in the root,
completes it, and then reads the descriptor's `committed` flag to see
whether the swap happened. Any thread that reads the root completes the
descriptor too, and such a helper sets `committed` only after its CAS on
the root. If the owner looks in between, the swap has happened but the
flag is still false, so clear() runs again and removes entries put after
the first clear had taken effect.

Helpers also decided commit or abort each for themselves.

The descriptor now records the decision once, in a volatile int set
through a static field updater (as MainNode and INodeBase do). Every
thread installs the root it names, and the owner returns that decision.
The decision replaces the `committed` flag.
```

For A the last paragraph says "with a compare-and-set on an AtomicInteger" instead.

## Rewriting the branches

When you replace the placeholder messages (or squash review follow-ups, if a maintainer asks), keep the old head as `backup/<date>/<branch>` before force-pushing.
