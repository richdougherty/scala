# `TrieMap.clear()` can run twice: notes for Rich

This branch is for you, not for maintainers: don't link to it from the issue or the PRs. It holds the fix branches, the checks, the reproducer and notes for writing the issue. Scala's LLM policy wants issues, PRs and commit messages written by you, so nothing here is text to paste. The commit messages on the fix branches are placeholders to rewrite.

## The bug

`scala.collection.concurrent.TrieMap.clear()` can take effect and then run a second time, removing entries that were put after the first run. Nothing reports it. Every release since `TrieMap` arrived in 2.10.0 has it, and so does Scala 3's own copy of the library (scala/scala3 `library/`, shipped as `scala-library` 3.x since 3.8).

`clear()` swaps the root with RDCSS. It puts a descriptor in `root`, completes it, and reads the descriptor's `committed` flag to learn whether the swap happened. Any thread that reads the root completes the descriptor too, and such a helper CASes the new root in first and sets `committed = true` after. If the owner looks between those two steps, the swap has happened but `committed` is still false, so `clear()` starts again and clears the new map. Helpers also each decide commit or abort for themselves.

The fix decides once. The descriptor gets a three-state decision (undecided, commit, abort). The first thread to complete it computes the same verdict as before (abort if `abort` is set or the old main node changed) and CASes it in. Every thread then installs the root the decision names, and the owner returns that decision.

[issue-notes.md](issue-notes.md) has the history that no order explains, the evidence, and what to say about how it was found.

## Status (2026-11-30)

- Not reported, no issue or PR upstream (scala/bug, scala/scala, scala/scala3 searched).
- Unchanged on scala/scala 2.13.x `15a46484e` and scala/scala3 main `d31cbd6c`. 2.13.19 is not released (only `v2.13.19-M1`).
- It no longer waits on the `Future` callbacks regression: upstream is fixing that one in scala/scala#11425.

## Fix branches

Two versions of the fix. They differ only in where the decision lives; the test is the same.

- **B (recommended): field updater.** A new `RDCSS_DescriptorBase.java` holds a `volatile int decision` and a static `AtomicIntegerFieldUpdater`, as `MainNode.java` and `INodeBase.java` do. `RDCSS_Descriptor` extends it, and `committed` goes. One int in the descriptor, no extra object per `clear()`.
- **A: AtomicInteger.** `RDCSS_Descriptor` gets `val decision = new AtomicInteger(0)` next to `committed`, which is still written but no longer read.

Why one field needs a Java base class: the decision has three states and the first verdict must win, so it needs a compare-and-set. A JDK field updater can't reach a Scala field (Scala fields are private in bytecode, and Scala 2 can't declare the static the updater needs), and `VarHandle` is out because the 2.13 library targets Java 8. `RDCSS_Descriptor` is `private[concurrent]`, so MiMa ignores the change.

| Repo, target | Option | Branch | Commit |
|---|---|---|---|
| scala/scala `2.13.x` | B | [`draft/triemap-clear-runs-twice-field-updater-2.13.x`](https://github.com/richdougherty/scala/tree/draft/triemap-clear-runs-twice-field-updater-2.13.x) | `30384581d` on `15a46484e` |
| scala/scala `2.13.x` | A | [`draft/triemap-clear-runs-twice-2.13.x`](https://github.com/richdougherty/scala/tree/draft/triemap-clear-runs-twice-2.13.x) | `c0066e1ec` on `15a46484e` |
| scala/scala3 `main` | B | [`draft/triemap-clear-runs-twice-field-updater-main`](https://github.com/richdougherty/scala3/tree/draft/triemap-clear-runs-twice-field-updater-main) | `4df8b779` on `d31cbd6c` |
| scala/scala3 `main` | A | [`draft/triemap-clear-runs-twice-main`](https://github.com/richdougherty/scala3/tree/draft/triemap-clear-runs-twice-main) | `d65f68f3` on `d31cbd6c` |

Each branch is one commit (fix + test), authored as you with a Claude co-author trailer. The Scala 3 commits are the 2.13.x change applied to `library/src` and `library/test`; the only difference is Scala 3's `MainNode[K, V] | Null` in the descriptor's signature, which the branch keeps.

The test is `TrieMapTest.clearDoesNotRemoveLaterPuts`, a bounded stress test: the bug can't be hit deterministically without a hook in the code. One thread loops `update("a", 1); clear()`, two threads call `get("x")` (which completes the clearer's swap for it), and the test thread waits until a clear is running and `"a"` is gone, puts `"w"`, waits for that `clear()` to return, and checks `"w"` is still there. It stops at the first lost put, after 20,000 checks or after 5 s. On a machine with fewer cores than threads it may not fail without the fix; it can't fail with it.

[CHECKS.md](CHECKS.md) has what was run on each branch. [prs.md](prs.md) has notes for the two PRs.

## Decisions for you

1. A or B. B is recommended: smaller, and it matches the file's own Java base classes.
2. Scala 3: two PRs (scala/scala and scala/scala3) or ask on the issue first. scala3's `library/` doesn't pick up 2.13.x changes, so it needs its own PR either way.
3. Before claiming in a PR that the GCAS abort path is unaffected, re-read the ordering argument (the fix also changes the path GCAS uses with `abort = true`).

## Reproducer

[`repro/run.sh`](repro/run.sh) runs `TrieMapClearStress.java` (plain Java, no build) against the published `scala-library`, then for 2.13.x with `repro/fix.diff` (option A) compiled into that version's `TrieMap.scala`. Needs a JDK, curl, unzip, patch and 4 CPUs. `MAVEN_REPO=<mirror>` if repo1 rate-limits.

```bash
repro/run.sh 2.13.18
```

```bash
repro/run.sh 3.10.1
```

`repro/` also has the diffs taken from the branches: `fix.diff` (A), `fix-field-updater.diff` (B), `test.diff`, and the Scala 3 commits as `scala3-*-and-test.diff`.
