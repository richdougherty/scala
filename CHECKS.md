# Checks

## Fix branches (run 2026-11-30, OpenJDK 21.0.12.1, 4 CPUs)

Each branch is one commit (fix + test). The checks, in order, from a clean worktree per branch:

1. Compile, then run `FutureTest` 20 times with the fix.
2. Revert the commit's main-code change (`git show HEAD -- <library sources> | git apply -R`), recompile, and run `FutureTest` 10 times.
3. Restore the fix and run the library's whole test suite and MiMa, as the project's CI does.

Steps 1 and 2 run the class with JUnit's `JUnitCore` on the test classpath sbt exports, with the `--add-opens` options scala/scala's build gives its test JVMs. Builds: scala/scala with sbt 1.13.0; scala/scala3 with its own sbt 1.12.1.

| Branch | Base | `FutureTest` with the fix | Fix reverted | Whole suite with the fix | MiMa |
|---|---|---|---|---|---|
| `draft/future-link-race-2.13.x` `5c0ce7e6e` | scala/scala 2.13.x `15a46484e` | 20 of 20 runs pass (9 tests) | 10 of 10 runs fail, only the new test, after 2–91 rounds | `junit/test`: 3,479 pass, 0 fail, 28 ignored | `library/mimaReportBinaryIssues`: clean |
| `draft/future-link-race-main` `6fd90241` | scala/scala3 main `d31cbd6c` | 20 of 20 pass (6 tests) | 10 of 10 fail, only the new test, after 1–59 rounds | `scala-library-nonbootstrapped/test`: 3,003 pass, 0 fail, 15 ignored | `scala-library-nonbootstrapped/mimaReportBinaryIssues`: clean |

The failure message without the fix is always the same, for example: `rounds whose futures link to each other, in 36 rounds expected:<0> but was:<1>`. The class takes 0.25–0.41 s a run with the fix (10,000 rounds).

The first 2.13.x run used `JUnitCore` without the build's `--add-opens` options; then the existing `firstCompletedOf must not leak references` test failed in every run (`InaccessibleObjectException` on `AtomicReference.value`), with and without the fix. Under sbt it passed (the `junit/test` run above). The table is the rerun with the options.

Scala 3 has a second library test job, `scala-library-bootstrapped/test` (the library built by the new compiler). Run on `6fd90241`: 3,003 pass, 0 fail, 15 ignored.

## Also checked (2026-11-30)

- `repro/fix.diff` and `repro/test.diff` also apply on top of scala/scala#11425 (upstream's fix for the callback regression, which changes `unregisterCallback` in the same file).

## Earlier runs (2026-11-13 and 2026-11-18)

- On scala/scala 2.13.x `762d80f17`: partest's future tests 5/5, including `t7336` (the 2013 `flatMap` leak test); the full `junit/test` merged with the other two Scala fixes, 3,446 pass. Not repeated on the new base; `linkRootOf` hasn't changed upstream since.
- `repro/run.sh`, 300,000 rounds, JDK 25: cycle rounds on 2.13.18 74,064; 2.13.19-M1 40,434; 3.10.1 62,995; 3.10.2-RC1 44,571; `isCompleted()` on one still spinning after 2 s each time. With `fix.diff`, 0 on 2.13.18 and 2.13.19-M1. Not run again: `repro/fix.diff` has the same changes as the branch.

## Not run

- scala/scala's full CI (`testAll`, partest as a whole), and scala3's compiler test suites.
- The fix in `repro/run.sh` on 3.x (the script runs 3.x stock only).
- Any test of the chain symptom (it needs a forced schedule).
- JDKs other than 21 for the branch checks.
