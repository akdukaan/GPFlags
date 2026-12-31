package me.ryanhamshire.GPFlags.util;

import me.ryanhamshire.GPFlags.hooks.PlaceholderApiHook;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permissible;

import java.util.Collection;
import java.util.Locale;

/**
 * Controls which PlaceholderAPI placeholders get filled in.
 * A percent sign with a backslash in front of it is shown as is instead of being part of a placeholder.
 */
public class PlaceholderUtil {

    public static final String PERMISSION_PREFIX = "gpflags.placeholders.";

    private static final String ESCAPED_PERCENT = "\\%";
    // Unused characters that stand in for text while it's being processed
    private static final char PERCENT = '\uE000';
    private static final char NAME = '\uE001';
    private static final char OWNER = '\uE002';

    /**
     * Fill in PlaceholderAPI placeholders, if it's installed, and remove the backslashes from escaped percent signs
     */
    public static String fill(Player player, String message) {
        message = message.replace(ESCAPED_PERCENT, String.valueOf(PERCENT));
        try {
            message = PlaceholderApiHook.addPlaceholders(player, message);
        } catch (Throwable ignored) {}
        return message.replace(PERCENT, '%');
    }

    /**
     * Escape a whole text, so that no placeholders in it get filled in
     */
    public static String escapeAll(String text) {
        return unescape(text).replace("%", ESCAPED_PERCENT);
    }

    public static String unescape(String text) {
        return text.replace(ESCAPED_PERCENT, "%");
    }

    /**
     * Escape the placeholders that someone doesn't have permission to use. %name% and %owner% are always allowed.
     *
     * @param text   Text that may have placeholders
     * @param setter Whoever wrote the text
     * @param denied Gets the placeholders that aren't allowed added to it
     * @return Text with those placeholders escaped
     */
    public static String escapeDenied(String text, Permissible setter, Collection<String> denied) {
        // GPFlags fills these in before PlaceholderAPI sees the text, in this order
        text = text.replace("%owner%", String.valueOf(OWNER)).replace("%name%", String.valueOf(NAME));

        int start = nextPercent(text, 0);
        while (start != -1) {
            int end = nextPercent(text, start + 1);
            if (end == -1) break;
            String content = text.substring(start + 1, end);

            // Read the text the same way PlaceholderAPI does
            int separator = findSeparator(content);
            int space = content.indexOf(' ');
            if (space != -1 && (separator == -1 || space < separator)) {
                start = end;
                continue;
            }
            if (separator == -1 || isAllowed(content, setter, denied)) {
                start = nextPercent(text, end + 1);
                continue;
            }

            text = text.substring(0, start) + ESCAPED_PERCENT + content + ESCAPED_PERCENT + text.substring(end + 1);
            // Percent signs may pair up differently now
            start = nextPercent(text, 0);
        }
        return restoreNames(text);
    }

    private static boolean isAllowed(String content, Permissible setter, Collection<String> denied) {
        boolean allowed = true;
        if (!hasPermission(content, setter)) {
            denied.add("%" + restoreNames(content) + "%");
            allowed = false;
        }
        // Some expansions fill in {placeholders} inside of their own
        for (int open = content.indexOf('{'); open != -1; open = content.indexOf('{', open + 1)) {
            int close = content.indexOf('}', open);
            if (close == -1) break;
            String inner = content.substring(open + 1, close);
            if (findSeparator(inner) == -1 || hasPermission(inner, setter)) continue;
            denied.add("{" + restoreNames(inner) + "}");
            allowed = false;
        }
        return allowed;
    }

    private static boolean hasPermission(String placeholder, Permissible setter) {
        return setter.hasPermission(PERMISSION_PREFIX + restoreNames(placeholder).toLowerCase(Locale.ROOT));
    }

    // Player names can have underscores, so a name can also turn the text around it into a placeholder
    private static int findSeparator(String content) {
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (c == '_' || c == NAME || c == OWNER) return i;
        }
        return -1;
    }

    private static int nextPercent(String text, int from) {
        int index = text.indexOf('%', from);
        while (index > 0 && text.charAt(index - 1) == '\\') {
            index = text.indexOf('%', index + 1);
        }
        return index;
    }

    private static String restoreNames(String text) {
        return text.replace(String.valueOf(OWNER), "%owner%").replace(String.valueOf(NAME), "%name%");
    }

}
