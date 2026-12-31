package me.ryanhamshire.GPFlags.util;

import me.ryanhamshire.GPFlags.GPFlags;
import me.ryanhamshire.GPFlags.GPFlagsConfig;
import me.ryanhamshire.GPFlags.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.bukkit.ChatColor.COLOR_CHAR;

public class MessagingUtil {

    // Spigot doesn't have Adventure, so only the nested Adventure class may mention its types
    private static final boolean HAS_ADVENTURE = hasAdventure();
    private static final String[] COLOR_TAGS = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};
    private static final String[] FORMAT_TAGS = {"obfuscated", "bold", "strikethrough", "underlined", "italic", "reset"};
    private static final String COLOR_CODES = "0123456789abcdef";
    private static final String FORMAT_CODES = "klmnor";
    private static final Pattern HEX_TAG = Pattern.compile("<#([A-Fa-f0-9]{6})>");

    private static boolean hasAdventure() {
        try {
            Class.forName("net.kyori.adventure.text.minimessage.MiniMessage");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Send a {@link Messages Message} to a player, or console if player is null
     *
     * @param receiver  Player to send message to, or null if to console
     * @param color     Color of message
     * @param messageID Message to send
     * @param args      Message parameters. Placeholders in these don't get filled in, because players can type them.
     */
    public static void sendMessage(@Nullable CommandSender receiver, String color, Messages messageID, String... args) {
        args = args.clone();
        for (int i = 0; i < args.length; i++) {
            args[i] = PlaceholderUtil.escapeAll(args[i]);
        }
        String message = GPFlags.getInstance().getFlagsDataStore().getMessage(messageID, args);
        if (message.isEmpty()) return;
        sendMessage(receiver, color + message);
    }

    public static void sendMessage(@Nullable CommandSender receiver, @NotNull String message) {
        if (message.isEmpty()) return;
        if (!(receiver instanceof Player)) {
            logToConsole(message);
            return;
        }
        Player player = (Player) receiver;
        message = PlaceholderUtil.fill(player, message);
        message = message.replace(COLOR_CHAR, '&');
        if (message.isEmpty()) return;

        if (HAS_ADVENTURE) {
            Adventure.sendMessage(player, message);
            return;
        }
        for (String part : message.split("\n")) {
            part = toLegacy(part);
            if (ChatColor.stripColor(part).isEmpty()) return;
            player.sendMessage(part);
        }
    }

    private static void logToConsole(String message) {
        message = PlaceholderUtil.unescape(message);
        String stripped = HAS_ADVENTURE ? Adventure.stripTags(message) : ChatColor.stripColor(toLegacy(message));
        GPFlags.getInstance().getLogger().info(stripped);
    }

    public static void sendActionbar(Player player, String message) {
        message = PlaceholderUtil.fill(player, message);
        message = message.replace(COLOR_CHAR, '&');
        if (message.isEmpty()) return;

        if (HAS_ADVENTURE) {
            Adventure.sendActionBar(player, message);
            return;
        }
        for (String part : message.split("\n")) {
            part = toLegacy(part);
            if (ChatColor.stripColor(part).isEmpty()) return;
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(part));
        }
    }

    public static void logFlagCommands(String log) {
        if (GPFlagsConfig.LOG_ENTER_EXIT_COMMANDS) logToConsole(log);
    }

    /**
     * We used to use <#rrggbb> but minimessage converter wont recognize that as a chatcolor
     * This converts <#rrggbb> to &#rrggbb
     * @param string
     * @return
     */
    private static String convertOriginalHexColors(String string) {
        string = string.replace(COLOR_CHAR, '&');
        Pattern hexPattern2 = Pattern.compile("<#([A-Fa-f0-9]){6}>");
        Matcher matcher = hexPattern2.matcher(string);
        while (matcher.find()) {
            String hexColor = "&" + matcher.group().substring(1, matcher.group().length() - 1);
            final String before = string.substring(0, matcher.start());
            final String after = string.substring(matcher.end());
            string = before + hexColor + after;
            matcher = hexPattern2.matcher(string);
        }
        return string;
    }

    public static String reserialize(String ampersandMessage) {
        ampersandMessage = convertOriginalHexColors(ampersandMessage);
        return HAS_ADVENTURE ? Adventure.reserialize(ampersandMessage) : ampersandToTags(ampersandMessage);
    }

    /**
     * Converts basic MiniMessage tags and ampersand codes to section sign codes, for servers without Adventure
     */
    private static String toLegacy(String message) {
        message = HEX_TAG.matcher(message).replaceAll("&#$1").replace("<grey>", "<gray>").replace("<dark_grey>", "<dark_gray>");
        for (int i = 0; i < COLOR_TAGS.length; i++) {
            message = message.replace("<" + COLOR_TAGS[i] + ">", "&" + COLOR_CODES.charAt(i)).replace("</" + COLOR_TAGS[i] + ">", "&r");
        }
        for (int i = 0; i < FORMAT_TAGS.length; i++) {
            message = message.replace("<" + FORMAT_TAGS[i] + ">", "&" + FORMAT_CODES.charAt(i)).replace("</" + FORMAT_TAGS[i] + ">", "&r");
        }
        // &#rrggbb to &x&r&r&g&g&b&b
        message = message.replaceAll("&#([A-Fa-f0-9])([A-Fa-f0-9])([A-Fa-f0-9])([A-Fa-f0-9])([A-Fa-f0-9])([A-Fa-f0-9])", "&x&$1&$2&$3&$4&$5&$6");
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    private static String ampersandToTags(String message) {
        message = message.replaceAll("&#([A-Fa-f0-9]{6})", "<#$1>");
        for (int i = 0; i < COLOR_TAGS.length; i++) {
            message = message.replaceAll("(?i)&" + COLOR_CODES.charAt(i), "<" + COLOR_TAGS[i] + ">");
        }
        for (int i = 0; i < FORMAT_TAGS.length; i++) {
            message = message.replaceAll("(?i)&" + FORMAT_CODES.charAt(i), "<" + FORMAT_TAGS[i] + ">");
        }
        return message;
    }

    private static class Adventure {
        static void sendMessage(Player player, String message) {
            Component component = MiniMessage.miniMessage().deserialize(message);
            player.sendMessage(component);
        }

        static void sendActionBar(Player player, String message) {
            Component component = MiniMessage.miniMessage().deserialize(message);
            player.sendActionBar(component);
        }

        static String stripTags(String message) {
            return MiniMessage.miniMessage().stripTags(message);
        }

        static String reserialize(String ampersandMessage) {
            Component component = LegacyComponentSerializer.legacyAmpersand().deserialize(ampersandMessage);
            return MiniMessage.miniMessage().serialize(component);
        }
    }
}
