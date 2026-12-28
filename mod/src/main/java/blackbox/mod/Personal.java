package blackbox.mod;

import blackbox.core.Privacy;
import net.minecraft.client.Minecraft;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Takes the names of the player and of the owner of this computer out of a text that somebody else has written. Any thread. */
final class Personal {
    private static final Pattern OWNER = word(System.getProperty("user.name")), COMPUTER = word(System.getenv("COMPUTERNAME"));
    private static final Pattern HOME = Pattern.compile("(?i)[a-z]:[\\\\/]+(users|пользователи|documents and settings)[\\\\/]+[^\\\\/\\s\"']+|/(home|Users)/[^/\\s\"']+");
    private static final Pattern ADDRESS = Pattern.compile("\\b\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?\\b");
    private static volatile Pattern player;
    private static volatile String playerOf;

    private Personal() {
    }

    private static Pattern word(String name) {
        return name == null || name.isBlank() ? null
                : Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])");
    }

    static String clean(String text) {
        if (text == null) return "none";
        if (Privacy.hidesShown(text) != null) return "hidden";
        String s = HOME.matcher(Blackbox.withoutPaths(text)).replaceAll("~");
        s = ADDRESS.matcher(s).replaceAll("address");
        s = without(s, COMPUTER, "computer");
        s = without(s, OWNER, "owner");
        Minecraft mc = Blackbox.game();
        String name = mc == null || mc.session == null ? null : mc.session.username;
        if (name != null && !name.equals(playerOf)) {
            player = word(name);
            playerOf = name;
        }
        return without(s, player, "player");
    }

    private static String without(String s, Pattern name, String instead) {
        return name == null ? s : name.matcher(s).replaceAll(Matcher.quoteReplacement(instead));
    }
}
