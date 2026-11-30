# Notes for writing the issue (not text to send)

Scala's LLM policy: issues, PRs and discussions "must be 100% human-written"; AI-assisted code is accepted if you understand every line and say how AI was used. These are facts to write from.

## Where

scala/bug, bug report template: <https://github.com/scala/bug/issues/new/choose>. One issue covers both repos; ask there whether scala/scala3 wants its own PR, or just open both.

## The history no order explains

The map holds `a`. Thread 1 calls `clear()`. During that call, thread 2 sees `get("a") == None`, so the clear has taken effect, and then does `put("b", 2)`. When `clear()` returns, `b` is gone. The clear would have to come before the `get` and after the `put`, but the `put` follows the `get`. So `clear()` isn't linearizable: it ran twice.

A cache or registry cleared while in use can lose entries added after the clear was visible to everyone. No exception, nothing logged.

`snapshot()` and `readOnlySnapshot()` take the same path, but there a repeat is harmless.

## Versions

- Every release since 2.10.0, by reading; runs recorded on 2.10.0, 2.11.12, 2.12.20, 2.13.18, 2.13.19-M1.
- Scala 3: up to 3.7 it uses the 2.13 library. From 3.8 it ships its own `scala-library` 3.x with the same `TrieMap` code; runs on 3.10.1 and 3.10.2-RC1 lose puts too.
- Not a regression, no deadline.

## Cause, with names to point at

In `src/library/scala/collection/concurrent/TrieMap.scala` (scala3: `library/src/...`):

- `RDCSS_ROOT` CASes an `RDCSS_Descriptor` into `root`, calls `RDCSS_Complete(abort = false)`, then returns `desc.committed`.
- `RDCSS_READ_ROOT` (every read of the root) finds a descriptor and calls `RDCSS_Complete` too.
- `RDCSS_Complete` does `CAS_ROOT(desc, nv)` and only then `desc.committed = true`.
- If the owner's own `RDCSS_Complete` runs between a helper's two steps, it finds the new root installed and returns; the owner reads `committed == false`, and `clear()` loops. `@volatile` doesn't help: it's the order of the two steps.
- Second, related: each helper decides commit or abort for itself (old main node unchanged, or `abort = true` from GCAS), and whichever CAS on the root wins decides.

## Evidence

`repro/run.sh` (plain Java against the published jar, 4 CPUs, JDK 25, 10 s per run, nothing forced; 2026-11-18):

| Build | checks | puts wiped |
|---|---|---|
| 2.13.18 | 736,729 | 1,962 |
| 2.13.18 + fix A | 715,381 | 0 |
| 2.13.19-M1 | 610,039 | 763 |
| 2.13.19-M1 + fix A | 1,236,029 | 0 |
| 3.10.1 | 1,439,212 | 4,387 |
| 3.10.2-RC1 | 1,244,339 | 3,509 |

The test in scala/scala's build: see [CHECKS.md](CHECKS.md).

scala/bug prefers a short Scala snippet. Either turn `TrieMapClearStress.java` into a scala-cli script of the same shape (and quote your own numbers), or attach the Java program.

## Already reported?

Searched 2026-11-30 (read-only): scala/bug has no issue on `clear()` running twice (the `TrieMap` hits are other bugs: scala/bug#12443 `filterInPlace`, scala/bug#7943 `getOrElseUpdate`, scala/bug#10177 `values.headOption`). No PR touching RDCSS in scala/scala or scala/scala3.

## How it was found

Say that a concurrency testing tool and an AI assistant found it, and that you reproduced it and wrote the text yourself. The PR says how AI was used for the code and test and that you checked them.
