import java.util.concurrent.atomic.AtomicLong;
import scala.collection.concurrent.TrieMap;

/**
 * scala.collection.concurrent.TrieMap: does clear() ever wipe a put that came after it took effect?
 * The clearer loops: put(a), then clear(). Helpers call get(x) all the time, so they often
 * complete the clearer's root swap for it. The writer waits until a clear is in flight and a is
 * already gone (so that clear has taken effect), then puts w; once that clear() has returned, and
 * if no later clear has started, w must still be there.
 *
 * Run: java -cp scala-library.jar:. TrieMapClearStress [seconds] [helpers]   (or ./run.sh)
 */
public class TrieMapClearStress {
    public static void main(String[] args) throws Exception {
        int seconds = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        int helpers = args.length > 1 ? Integer.parseInt(args[1]) : 2;
        TrieMap<String, Integer> m = new TrieMap<>();
        AtomicLong started = new AtomicLong(), finished = new AtomicLong();
        long deadline = System.nanoTime() + seconds * 1_000_000_000L;
        Thread clearer = new Thread(() -> {
            while (System.nanoTime() < deadline) {
                m.update("a", 1);
                started.incrementAndGet();
                m.clear();
                finished.incrementAndGet();
            }
        });
        for (int h = 0; h < helpers; h++) {
            Thread t = new Thread(() -> { while (System.nanoTime() < deadline) m.get("x"); });
            t.setDaemon(true);
            t.start();
        }
        clearer.start();
        long checks = 0, lost = 0;
        for (int i = 0; System.nanoTime() < deadline; i++) {
            long s = started.get();
            if (finished.get() != s - 1) continue;          // no clear in flight
            if (m.get("a").isDefined()) continue;           // it hasn't taken effect yet
            m.put("w", i);
            if (started.get() != s) continue;               // a later clear started: no conclusion
            while (finished.get() < s && System.nanoTime() < deadline) Thread.onSpinWait();
            if (started.get() != s) continue;
            checks++;
            if (m.get("w").isEmpty() && started.get() == s) {
                lost++;
                if (lost <= 3) System.out.println("lost: put(w) after clear #" + s + " took effect, gone after it returned");
            }
            m.remove("w");
        }
        clearer.join();
        System.out.println(checks + " checks, " + lost + " puts wiped by a clear that had already taken effect"
                + (lost > 0 ? "  => BUG" : ""));
    }
}
