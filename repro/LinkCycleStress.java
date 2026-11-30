import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import scala.concurrent.ExecutionContext;
import scala.concurrent.Future;
import scala.concurrent.Promise;
import scala.concurrent.Promise$;
import scala.runtime.BoxedUnit;

/**
 * Real-JVM stress test, nothing forced: two flatMaps whose functions return each other's
 * result, started at the same moment on two threads. Neither future can ever complete (a program error), but run
 * one after the other the second link sees the first and stops, so the futures just never complete. Linked at the
 * same moment, both links can succeed, and the two promises point at each other: a cycle of Links. Every later
 * onComplete, isCompleted, value, Await or toString on either future then loops for ever at 100% CPU.
 *
 * The program never calls those (they would hang). After each round it walks the promise state by hand: a
 * DefaultPromise is an AtomicReference whose value is callbacks, a Try, or, when linked, a Link to the next promise
 * (2.13) or the next promise itself (2.12).
 *
 * <p>Run: {@code java -cp [overlay]:scala-library-<v>.jar:. LinkCycleStress rounds}
 */
public class LinkCycleStress {
    // Runs callbacks on the calling thread (like 2.13's ExecutionContext.parasitic, but works on 2.12 too).
    static final ExecutionContext EC = scala.concurrent.ExecutionContext$.MODULE$.fromExecutor(Runnable::run);
    static final String LINK = "scala.concurrent.impl.Promise$Link";
    // In 2.12, a flatMap result is exactly this class, and a linked one holds the next one as its state. (In 2.13
    // results are Transformations, which are also callbacks, so only a Link counts there.)
    static final String DP_212 = "scala.concurrent.impl.Promise$DefaultPromise";


    /** The promise `o`'s state points to (if it is a Link), else null. */
    static Object next(Object o) {
        Object s = ((AtomicReference<?>) o).get();
        if (s == null) return null;
        if (s.getClass().getName().equals(LINK)) return ((AtomicReference<?>) s).get(); // 2.13: Link(next)
        if (s.getClass().getName().equals(DP_212)) return s;                            // 2.12: the next promise itself
        return null;
    }

    /** True if following links from `o` comes back to a promise already seen. */
    static boolean cycle(Object o) {
        java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Object p = o; p != null; p = next(p)) {
            if (!seen.add(p)) return true;
        }
        return false;
    }

    static volatile Promise<BoxedUnit> g1, g2;
    static final AtomicInteger go = new AtomicInteger(), done = new AtomicInteger();

    static Thread completer(int rounds, boolean first) {
        return new Thread(() -> {
            for (int r = 1; r <= rounds; r++) {
                while (go.get() < r) Thread.onSpinWait();
                for (int i = (r * (first ? 7 : 3)) % 32; i > 0; i--) Thread.onSpinWait(); // vary who's first
                (first ? g1 : g2).success(BoxedUnit.UNIT);
                done.incrementAndGet();
            }
        });
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        int rounds = Integer.parseInt(args[0]);
        completer(rounds, true).start();
        completer(rounds, false).start();
        int cycles = 0;
        Future<?> firstCycle = null;
        long t0 = System.nanoTime();
        for (int r = 1; r <= rounds; r++) {
            Promise<BoxedUnit> a = Promise$.MODULE$.apply(), b = Promise$.MODULE$.apply();
            Future<Integer>[] o = new Future[2];
            o[0] = a.future().flatMap(u -> o[1], EC);
            o[1] = b.future().flatMap(u -> o[0], EC);
            g1 = a;
            g2 = b;
            go.set(r);
            while (done.get() < 2 * r) Thread.onSpinWait();
            if (cycle(o[0]) || cycle(o[1])) {
                cycles++;
                if (firstCycle == null) firstCycle = o[0];
                if (cycles <= 3) System.out.println("round " + r + ": the two futures' promises link to each other (a cycle)");
            }
        }
        if (firstCycle != null) {
            // The user-visible symptom: isCompleted() on a future of a cycle round never returns (it spins).
            Future<?> f = firstCycle;
            Thread t = new Thread(() -> f.isCompleted(), "isCompleted");
            t.setDaemon(true);
            t.start();
            t.join(2000);
            System.out.println(t.isAlive()
                    ? "isCompleted() on a future of a cycle round: still running after 2 s (spinning: "
                      + t.getState() + ")"
                    : "isCompleted() on a future of a cycle round returned");
        }
        System.out.printf("cycle: %d rounds, %d with a Link cycle (%.1f s)%n", rounds, cycles, (System.nanoTime() - t0) / 1e9);
        System.exit(0);
    }
}
