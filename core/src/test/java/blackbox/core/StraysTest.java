package blackbox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class StraysTest {
    static final int BUSY = 0, RARE = 1, FINE = 2;
    final Strays strays = new Strays(new Strays.Spot[]{new Strays.Spot("pool", true, null), new Strays.Spot("block", false, null),
            new Strays.Spot("copy", true, "it is a copy")}, f -> f.getMethodName().equals("touch"));
    final List<Event> told = new ArrayList<>();
    final List<StackTraceElement[]> stacks = new ArrayList<>();

    void touch(int spot, int times) {
        for (int i = 0; i < times; i++) if (strays.count(spot)) strays.look(spot, "here");
    }

    void first(int spot, int times) {
        touch(spot, times);
    }

    void second(int spot, int times) {
        touch(spot, times);
    }

    void flood(int times) {
        first(BUSY, times);
    }

    void place() {
        first(RARE, 1);
    }

    static void on(String name, Runnable work) throws InterruptedException {
        Thread t = new Thread(work, name);
        t.start();
        t.join();
    }

    void tick(long tick) {
        strays.tick = tick;
        strays.tell((e, stack) -> {
            e.id = told.size() + 1;
            told.add(e);
            stacks.add(stack);
            return e.id;
        });
    }

    String text() {
        StringBuilder s = new StringBuilder();
        for (Event e : told) s.append(e.name).append(' ').append(e.who).append(' ').append(e.fields).append('\n');
        told.clear();
        return s.toString();
    }

    @Test
    void aFloodIsOneStackAndThenNumbers() throws Exception {
        tick(1);
        int[] times = {1_000_000};
        Runnable flood = () -> flood(times[0]);
        on("Light Thread 1 (2026-12-22T01:00+05:00[Asia/Almaty])", flood);
        tick(2);
        assertEquals("thread_violation Light_Thread {what=pool, at=here, seen=1}\n", text());
        assertEquals("first", stacks.get(0)[0].getMethodName());
        tick(150);
        assertEquals("", text());
        tick(201);
        assertEquals("thread_repeat Light_Thread {what=pool, times=999999, total=1000000, first=e1}\n", text());
        tick(401);
        assertEquals("", text(), "nothing new, nothing said");
        times[0] = 5;
        on("Light Thread 2", flood);
        tick(601);
        assertEquals("thread_repeat Light_Thread {what=pool, times=5, total=1000005, first=e1}\n", text());
    }

    @Test
    void anotherCallerIsAnotherPlace() throws Exception {
        on("a", () -> {
            first(RARE, 100);
            second(RARE, 1);
        });
        tick(0);
        assertEquals(2, told.stream().filter(e -> e.name.equals("thread_violation")).count());
        assertEquals("thread_repeat", told.get(2).name);
    }

    @Test
    void theStackIsToldAgainBeforeTheBlackBoxForgetsIt() throws Exception {
        Runnable place = this::place;
        on("a", place);
        tick(0);
        text();
        tick(6200);
        assertEquals("", text(), "it did not happen again");
        on("a", place);
        tick(6400);
        String said = text();
        assertTrue(said.contains("thread_violation a {what=block, at=here, again=e1}"), said);
    }

    @Test
    void repeatsLeadToTheFirstStackEvenIfItCameBeforeTheCount() throws Exception {
        on("a", () -> strays.look(RARE, "here"));
        tick(0);
        on("a", () -> first(RARE, 2));
        tick(1);
        text();
        tick(200);
        assertEquals("thread_repeat a {what=block, times=1, total=2, first=e1}\n", text());
    }

    @Test
    void harmlessThingsAreExplainedOnce() throws Exception {
        for (int i = 0; i < 3; i++) on("Builder " + i, () -> first(FINE, 1000));
        tick(0);
        tick(200);
        assertEquals("thread_known Builder {what=copy, at=here, why=it is a copy}\n", text());
    }
}
