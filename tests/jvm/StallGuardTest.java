package com.example.autosubs;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** An encoder that stops taking frames must not hang the export for ever. */
public class StallGuardTest {
    static int ok;
    static void check(boolean c, String m) { if (!c) throw new AssertionError(m); ok++; }
    static void hold(CountDownLatch l) { try { l.await(); } catch (InterruptedException e) { throw new RuntimeException(e); } }

    public static void main(String[] a) throws Exception {
        // ordinary calls: nobody interferes
        AtomicInteger helped = new AtomicInteger(), broke = new AtomicInteger(), ran = new AtomicInteger();
        StallGuard g = new StallGuard(300, 20, new Cancel(), () -> { helped.incrementAndGet(); return false; }, broke::incrementAndGet);
        for (int i = 0; i < 1000; i++) g.call(ran::incrementAndGet);
        Thread.sleep(400);   // a long pause between the calls is not a stall
        g.call(ran::incrementAndGet);
        check(ran.get() == 1001 && broke.get() == 0, "calls just run");
        g.close();

        // waiting for us to take the ready frames: relief lets it go
        CountDownLatch full = new CountDownLatch(3);
        StallGuard g2 = new StallGuard(300, 20, new Cancel(), () -> { full.countDown(); return true; }, broke::incrementAndGet);
        g2.call(() -> hold(full));
        check(broke.get() == 0 && g2.relieved >= 3, "relieved, not broken");
        g2.close();

        // slow but alive: longer than the limit in total
        CountDownLatch slow = new CountDownLatch(30);
        StallGuard g3 = new StallGuard(300, 20, new Cancel(), () -> { slow.countDown(); return true; }, broke::incrementAndGet);
        g3.call(() -> hold(slow));
        check(broke.get() == 0, "slow is not stalled");
        g3.close();

        // dead: broken after the limit
        CountDownLatch dead = new CountDownLatch(1);
        StallGuard g4 = new StallGuard(200, 20, new Cancel(), () -> false, dead::countDown);
        long t = System.nanoTime();
        try { g4.call(() -> hold(dead)); check(false, "must throw"); } catch (StallGuard.Stalled e) { ok++; }
        long ms = (System.nanoTime() - t) / 1_000_000;
        check(ms >= 190 && ms < 2000, "after the limit: " + ms);

        // cancelled while it hangs
        CountDownLatch c1 = new CountDownLatch(1);
        Cancel cn = new Cancel();
        StallGuard g5 = new StallGuard(60_000, 20, cn, () -> false, c1::countDown);
        new Thread(() -> { try { Thread.sleep(100); } catch (InterruptedException ignored) { } cn.flag = true; }).start();
        try { g5.call(() -> hold(c1)); check(false, "must throw"); } catch (java.util.concurrent.CancellationException e) { ok++; }

        // the help itself fails (no space for the file): the real reason comes out
        CountDownLatch c2 = new CountDownLatch(1);
        StallGuard g6 = new StallGuard(60_000, 20, new Cancel(), () -> { throw new java.io.IOException("no space"); }, c2::countDown);
        try { g6.call(() -> hold(c2)); check(false, "must throw"); } catch (java.io.IOException e) { check("no space".equals(e.getMessage()), "the reason"); }
        System.out.println("StallGuardTest ok: " + ok);
    }
}
