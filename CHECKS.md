# Checks

## Fix branches (run 2026-11-30, OpenJDK 21.0.12.1, 4 CPUs)

Each branch is one commit (fix + test). The checks, in order, from a clean worktree per branch:

1. Compile, then run `TrieMapTest` 20 times with the fix.
2. Revert the commit's main-code change (`git show HEAD -- <library sources> | git apply -R`), recompile, and run `TrieMapTest` 10 times.
3. Restore the fix and run the library's whole test suite and MiMa, as the project's CI does.

Steps 1 and 2 run the class with JUnit's `JUnitCore` on the test classpath sbt exports, with the `--add-opens` options scala/scala's build gives its test JVMs. Builds: scala/scala with sbt 1.13.0; scala/scala3 with its own sbt 1.12.1.

| Branch | Base | `TrieMapTest` with the fix | Fix reverted | Whole suite with the fix | MiMa |
|---|---|---|---|---|---|
| `draft/triemap-clear-runs-twice-field-updater-2.13.x` (B) `30384581d` | scala/scala 2.13.x `15a46484e` | 20 of 20 runs pass (23 tests) | 10 of 10 runs fail, only the new test, after 55–1,318 checks | `junit/test`: 3,479 pass, 0 fail, 28 ignored | `library/mimaReportBinaryIssues`: clean |
| `draft/triemap-clear-runs-twice-2.13.x` (A) `c0066e1ec` | scala/scala 2.13.x `15a46484e` | 20 of 20 pass | 10 of 10 fail, only the new test, after 9–9,791 checks | `junit/test`: 3,479 pass, 0 fail, 28 ignored | clean |
| `draft/triemap-clear-runs-twice-field-updater-main` (B) `4df8b779` | scala/scala3 main `d31cbd6c` | 20 of 20 pass (23 tests) | 10 of 10 fail, only the new test, after 56–1,193 checks | `scala-library-nonbootstrapped/test`: 3,003 pass, 0 fail, 15 ignored | `scala-library-nonbootstrapped/mimaReportBinaryIssues`: clean |
| `draft/triemap-clear-runs-twice-main` (A) `d65f68f3` | scala/scala3 main `d31cbd6c` | 20 of 20 pass | 10 of 10 fail, only the new test, after 52–524 checks | `scala-library-nonbootstrapped/test`: 3,003 pass, 0 fail, 15 ignored | clean |

The failure message without the fix is always the same, for example: `puts removed by a clear() that had already taken effect, in 123 checks expected:<0> but was:<1>`.

The whole class takes 6.3–6.6 s a run with the fix and 6.2–6.3 s with it reverted (where the new test stops at its first lost put), so with the fix the new test adds well under half a second.

Scala 3 has a second library test job, `scala-library-bootstrapped/test` (the library built by the new compiler). Run on option B (`4df8b779`): 3,003 pass, 0 fail, 15 ignored. Not run on option A.

## Earlier runs (2026-11-13 and 2026-11-18)

- On scala/scala 2.13.x `762d80f17` (option A and B as two branches then): scalacheck `ConcurrentTrieMapProps` 7/7, partest TrieMap tests 3/3 and the serialization tests (`jvm/serialization`, `serialization-new`), MiMa clean. Not repeated on the new base; `TrieMap.scala` hasn't changed upstream since.
- `repro/run.sh`, 10 s per run, 4 CPUs, JDK 25: stock loses puts on 2.13.18 (1,962 of 736,729 checks), 2.13.19-M1 (763), 3.10.1 (4,387) and 3.10.2-RC1 (3,509); with fix A, 0 on 2.13.18 and 2.13.19-M1. Not run again: `repro/fix.diff` has the same changes as the branch.

## Not run

- scala/scala's full CI (`testAll`, partest as a whole), and scala3's compiler test suites.
- Fix B in `repro/run.sh` (the script compiles a single `.scala` file; B adds a `.java` one).
- JDKs other than 21 for the branch checks.
