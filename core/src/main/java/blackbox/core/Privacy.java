package blackbox.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides what of a finished line of chat may be written. Everything not known to be harmless is hidden: a line hidden
 * for nothing costs a line, a password written costs an account.
 */
public final class Privacy {
    /** Commands that are written with all their words. None of them takes a secret or a private message. */
    private static final Set<String> OPEN = set("help mods stop save list clear gamemode gm give god heal id mobs summon tp teleport time clock "
            + "weather toggledownfall ride hat kill killall warp spawn home sethome whoami seed difficulty perm back fly");
    /** Written by name only: the rest is a message to somebody, or a name. */
    private static final Set<String> NAMED = set("say me tell msg w r tpa kick ban pardon ban-ip pardon-ip op deop whitelist reloadcryonicconfig");
    private static final Set<String> SECRET = set("login log logon signin register reg password pass passwd pw changepassword changepass changepw cp "
            + "unregister unreg auth authme pin token code email recovery");
    private static final String[] NEAR = {"login", "register", "password", "changepassword"};
    private static final Pattern ANYWHERE = Pattern.compile("(?i)passw|парол|\\bpwd\\b|token");
    /** One word of letters and digits together: how a password looks when a server asks for it in the chat. */
    private static final Pattern ALONE = Pattern.compile("(?=.*\\d)(?=.*\\p{L})\\S{6,}");
    private static final Pattern COMMAND = Pattern.compile("(?:^|[\\s'\"(<:])/\\s*([^\\s/'\"]+)");
    private static final String RUSSIAN = "йцукенгшщзхъфывапролджэячсмитьбю", ENGLISH = "qwertyuiop[]asdfghjkl;'zxcvbnm,.";

    private Privacy() {
    }

    private static Set<String> set(String words) {
        return new HashSet<>(Arrays.asList(words.split(" ")));
    }

    /** Why the line must not be written, or null when it may be. Pasted: something in it came from the clipboard. */
    public static String hides(String line, boolean pasted) {
        if (pasted) return "pasted";
        String s = line.trim();
        if (s.isEmpty()) return null;
        String first = s.split("\\s+", 2)[0];
        // on the Russian layout the key of "/" types "."
        boolean command = first.length() > 1 && "/\\.!".indexOf(first.charAt(0)) >= 0 && first.charAt(1) != first.charAt(0);
        if (command) return first.charAt(0) == '/' && OPEN.contains(first.substring(1)) && !ANYWHERE.matcher(s).find() ? null : "command";
        return s.startsWith("/") || resembles(first) || ANYWHERE.matcher(s).find() || ALONE.matcher(s).matches() ? "like_password" : null;
    }

    /** The name of a command that may be named although the line is hidden, or null. */
    public static String command(String line) {
        String first = line.trim().split("\\s+", 2)[0];
        String name = first.startsWith("/") ? first.substring(1) : "";
        return OPEN.contains(name) || NAMED.contains(name) ? name : null;
    }

    /** The same question about a line that the game shows: it may repeat what was typed. */
    public static String hidesShown(String line) {
        if (ANYWHERE.matcher(line).find()) return "like_password";
        Matcher m = COMMAND.matcher(line);
        while (m.find()) {
            String name = m.group(1);
            boolean alone = m.end() == line.length() || line.substring(m.end()).trim().isEmpty();
            if (!OPEN.contains(name) && !NAMED.contains(name) && (!alone || resembles(name))) return "command";
        }
        return null;
    }

    private static boolean resembles(String word) {
        StringBuilder letters = new StringBuilder();
        for (char c : word.toLowerCase(Locale.ROOT).toCharArray()) {
            int at = RUSSIAN.indexOf(c);
            if (at >= 0) c = ENGLISH.charAt(at);
            if (c >= 'a' && c <= 'z') letters.append(c);
        }
        String w = letters.toString();
        if (SECRET.contains(w)) return true;
        for (String n : NEAR) if (w.length() > 3 && distance(w, n) <= (n.length() > 5 ? 2 : 1)) return true;
        return false;
    }

    /** Swapped neighbours count as one mistake. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    d[i][j] = i + j;
                    continue;
                }
                d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
            }
        }
        return d[a.length()][b.length()];
    }

    /** Without colours, the player's name and anything endless. */
    public static String plain(String text, String playerName) {
        String s = text.replaceAll("\u00a7.", "").replaceAll("[\\p{Cntrl}]", " ").trim();
        if (playerName != null && !playerName.isEmpty()) s = s.replaceAll("(?iu)" + Pattern.quote(playerName), "player");
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
