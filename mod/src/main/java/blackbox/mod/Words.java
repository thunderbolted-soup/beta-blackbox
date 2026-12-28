package blackbox.mod;

import net.minecraft.client.resource.language.TranslationStorage;

import java.io.IOException;
import java.io.InputStream;
import java.util.IllegalFormatException;
import java.util.Properties;

/**
 * Everything the mod says to the player, in the language of the game. Without a translation, or when the font has no
 * such letters, it is English: the font of the game skips letters it does not know, and the label would be empty.
 */
public final class Words {
    private static final Properties ENGLISH = new Properties();

    static {
        try (InputStream in = Words.class.getResourceAsStream("/assets/blackbox/stationapi/lang/en_US.lang")) {
            ENGLISH.load(in);
        } catch (IOException | NullPointerException e) {
            org.slf4j.LoggerFactory.getLogger("Blackbox").warn("The mod has lost its own words", e);
        }
    }

    private Words() {
    }

    public static String get(String key, Object... args) {
        String english = ENGLISH.getProperty(key, key), said = TranslationStorage.getInstance().get(key);
        if (said.equals(key) || !drawable(said)) said = english;
        try {
            return args.length == 0 ? said : String.format(said, args);
        } catch (IllegalFormatException e) {
            return String.format(english, args);
        }
    }

    private static boolean drawable(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7') i++; // a color code
            else if (c > '~' && Blackbox.game().textRenderer.getWidth(String.valueOf(c)) == 0) return false;
        }
        return true;
    }
}
