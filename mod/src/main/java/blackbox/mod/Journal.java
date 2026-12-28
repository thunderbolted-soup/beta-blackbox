package blackbox.mod;

import blackbox.core.Event;
import blackbox.core.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Warnings and errors of the game and its mods, from the log and from what they print. Called on any thread: names are
 * taken out here, the game thread only writes what is ready. The same line again is counted, not repeated.
 */
final class Journal {
    private static final int LENGTH = 300, CALLS = 6, KNOWN = 300;
    private static final Pattern BAD = Pattern.compile("(?i)\\berrors?\\b|exception|\\bfail(ed|ure)?\\b|mismatch|\\bwarn(ing)?\\b|not a valid|corrupt");
    private static final Pattern LOGGED = Pattern.compile("^\\[\\d\\d:\\d\\d:\\d\\d]");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /** Lines told already and how often they came again since. */
    private static final Map<String, int[]> AGAIN = new HashMap<>();

    private Journal() {
    }

    static void start() {
        try {
            Log.attach();
        } catch (Throwable t) {
            Blackbox.missing("the log of the game", t); // another launcher may bring another library
        }
        System.setErr(new PrintStream(new Lines(System.err, true), true, Charset.defaultCharset()));
        System.setOut(new PrintStream(new Lines(System.out, false), true, Charset.defaultCharset()));
    }

    /** Apart, so that the rest works without the library. */
    private static final class Log {
        static void attach() {
            LoggerContext context = (LoggerContext) LogManager.getContext(LogManager.class.getClassLoader(), false);
            Appender ours = new AbstractAppender("Blackbox", null, null, true, Property.EMPTY_ARRAY) {
                @Override
                public void append(LogEvent e) {
                    if (e.getLoggerName().equals("Blackbox")) return;
                    Throwable t = e.getThrown();
                    tell(e.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.ERROR) ? Level.ERROR : Level.WARN, e.getLoggerName(),
                            e.getMessage().getFormattedMessage(), t == null ? null : String.valueOf(t), t == null ? null : calls(t));
                }
            };
            ours.start();
            context.getConfiguration().getRootLogger().addAppender(ours, org.apache.logging.log4j.Level.WARN, null);
            context.updateLoggers();
        }
    }

    private static String calls(Throwable t) {
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        StringBuilder s = new StringBuilder();
        StackTraceElement[] all = t.getStackTrace();
        for (int i = 0; i < Math.min(CALLS, all.length); i++) {
            s.append(i == 0 ? "" : " < ").append(all[i].getClassName().replace("net.minecraft.", "")).append('.').append(all[i].getMethodName());
        }
        return s.toString();
    }

    private static void tell(Level level, String from, String text, String error, String stack) {
        try {
            String line = shorter(Personal.clean(text)), key = from + ": " + NUMBER.matcher(line).replaceAll("#") + (error == null ? "" : " " + error);
            synchronized (AGAIN) {
                int[] times = AGAIN.get(key);
                if (times != null) {
                    times[0]++;
                    return;
                }
                if (AGAIN.size() < KNOWN) AGAIN.put(key, new int[1]);
            }
            Event e = new Event(level, "system", "log", "game").with("from", Personal.clean(from)).with("text", line)
                    .with("thread", blackbox.core.Strays.kind(Thread.currentThread().getName()));
            if (error != null) e.with("error", shorter(Personal.clean(error)));
            if (stack != null && !stack.isEmpty()) e.with("stack", stack);
            Watcher.tell(e);
        } catch (Throwable t) {
            // a log must never break what writes to it
        }
    }

    private static String shorter(String s) {
        s = s.strip().replaceAll("[\\p{Cntrl}]+", " ");
        return s.length() > LENGTH ? s.substring(0, LENGTH) + "..." : s;
    }

    private static int seconds;

    /** Once a second from the watcher: every ten the repeats are told. */
    static void repeated() {
        if (++seconds % 10 != 0) return;
        synchronized (AGAIN) {
            AGAIN.forEach((key, times) -> {
                if (times[0] > 0) Watcher.tell(new Event(Level.WARN, "system", "log_repeat", "game").with("text", shorter(key)).with("times", times[0]));
                times[0] = 0;
            });
        }
    }

    /** Passes everything on and reads along. A stack trace becomes one event with its first line. */
    private static final class Lines extends OutputStream {
        private final PrintStream to;
        private final boolean err;
        private final java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream(200);
        private String head;
        private StringBuilder calls;
        private int count;

        Lines(PrintStream to, boolean err) {
            this.to = to;
            this.err = err;
        }

        @Override
        public synchronized void write(int b) {
            to.write(b);
            take(b);
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            to.write(b, off, len);
            for (int i = off; i < off + len; i++) take(b[i]);
        }

        @Override
        public void flush() {
            to.flush();
        }

        private void take(int b) {
            if (b != '\n') {
                if (line.size() < 2000 && b != '\r') line.write(b);
                return;
            }
            String s = line.toString(Charset.defaultCharset());
            line.reset();
            if (head != null && s.startsWith("\tat ")) {
                if (count++ < CALLS) calls.append(calls.isEmpty() ? "" : " < ").append(s.substring(4).replaceAll("\\(.*", "").replaceAll("^.*//", "").replace("net.minecraft.", ""));
                if (count == CALLS) end();
                return;
            }
            end();
            if (s.isBlank() || LOGGED.matcher(s).find() || s.startsWith("\t") || !err && !BAD.matcher(s).find()) return;
            if (err && (s.contains("Exception") || s.contains("Error"))) { // its calls come next
                head = s;
                calls = new StringBuilder();
                count = 0;
            } else tell(Level.WARN, err ? "System.err" : "System.out", s, null, null);
        }

        private void end() {
            if (head != null) tell(Level.WARN, "System.err", head, null, calls.toString());
            head = null;
        }
    }
}
