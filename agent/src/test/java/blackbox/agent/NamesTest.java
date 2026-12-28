package blackbox.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class NamesTest {
    private static final String TABLE = "tiny\t2\t0\tintermediary\tclientOfficial\tserverOfficial\tnamed\n"
            + "c\tnet/class_57\tsn\tlq\tgame/Entity\n"
            + "\tm\t(Lnet/class_57;I)Z\tmethod_1\ta\ta\tdamage\n"
            + "\tm\t(I)V\tmethod_2\ta\ta\tdamage\n"
            + "\tm\t()V\tmethod_4\t\tz\tserverOnly\n"
            + "c\tnet/class_127\tls\tlo\tgame/LivingEntity\n"
            + "\tm\t(F)V\tmethod_3\tb\tb\theal\n"
            + "c\tnet/class_9\ta\tb\tgame/one/Input\n"
            + "c\tnet/class_8\tc\td\tgame/two/Input\n";
    @TempDir
    Path dir;

    private Names names(int column) throws Exception {
        Path file = dir.resolve("mappings.tiny");
        Files.write(file, TABLE.getBytes(StandardCharsets.UTF_8));
        return new Names(file, column);
    }

    @Test
    void bothNamesOfAMethod() throws Exception {
        assertEquals("sn.a(Lsn;I)Z", names(Names.OFFICIAL).method("Entity", "damage", "Entity", "int").toString());
        assertEquals("sn.a(I)V", names(Names.OFFICIAL).method("Entity", "damage", "int").toString());
        assertEquals("net/class_57.method_1(Lnet/class_57;I)Z", names(Names.INTERMEDIARY).method("Entity", "damage", "Entity", "int").toString());
    }

    @Test
    void whoOverridesAMethodCallsItTheSame() throws Exception {
        assertEquals("ls.a(Lsn;I)Z", names(Names.OFFICIAL).method("LivingEntity", "damage", "Entity", "int").toString());
    }

    @Test
    void whatIsNotThereIsSaid() throws Exception {
        Names n = names(Names.OFFICIAL);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> n.method("Entity", "hurt", "int")).getMessage().contains("no method Entity.hurt(int)"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> n.cls("Zombie")).getMessage().contains("no class Zombie"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> n.cls("Input")).getMessage().contains("more than one class Input"));
        assertThrows(IllegalArgumentException.class, () -> n.method("Entity", "serverOnly"));
        assertEquals("a", n.cls("game/one/Input"));
    }

    @Test
    void aLineNumberNamesTheMethod() throws Exception {
        Names n = names(Names.OFFICIAL);
        assertEquals("Entity.damage", n.readable(new StackTraceElement("sn", "a", null, n.number("sn", "a", "(I)V"))));
        assertEquals("LivingEntity.damage", n.readable(new StackTraceElement("ls", "a", null, n.number("ls", "a", "(Lsn;I)Z"))));
        assertEquals("LivingEntity.x", n.readable(new StackTraceElement("ls", "x", null, n.number("ls", "x", "()V"))));
        assertEquals("java.lang.Thread.run", n.readable(new StackTraceElement("java.lang.Thread", "run", null, 5)));
    }

    @Test
    void steps() {
        Steps s = Steps.of("t", Arrays.asList("# a remark", "", "at 5 place 8.5 101 8.5 # there", "at 5 time 6000", "at 9 end"));
        assertEquals("[place 8.5 101 8.5, time 6000]", s.at(5).toString());
        assertEquals("[end]", s.at(9).toString());
        assertTrue(s.at(6).isEmpty());
        for (String bad : new String[]{"at 5 place 8.5", "at x end", "at 5 jump", "end"}) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> Steps.of("t", Arrays.asList("", bad))).getMessage().contains("line 2"), bad);
        }
    }
}
