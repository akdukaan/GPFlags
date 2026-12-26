package me.ryanhamshire.GPFlags.commands;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.ryanhamshire.GPFlags.*;
import me.ryanhamshire.GPFlags.flags.FlagDefinition;
import me.ryanhamshire.GPFlags.flags.FlagDescriptions;
import me.ryanhamshire.GPFlags.flags.FlagParameterType;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import me.ryanhamshire.GPFlags.util.MessagingUtil;
import me.ryanhamshire.GPFlags.util.Util;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Native dialog editor. Mutations delegate to the commands so their validation stays authoritative. */
public class CommandClaimFlagsDialog implements TabExecutor {
    private static final int PAGE_SIZE = 12;
    /**
     * Flags that were set when each player opened the dialog. The list keeps this order until the
     * dialog is opened again, so a flag doesn't jump away right after the player changes it.
     */
    private final Map<UUID, ListOrder> listOrders = new ConcurrentHashMap<>();

    private static final class ListOrder {
        final long claimId;
        final Set<String> setFlags;

        ListOrder(long claimId, Set<String> setFlags) {
            this.claimId = claimId;
            this.setFlags = setFlags;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("gpflags.command.setclaimflag")) {
            MessagingUtil.sendMessage(sender, TextMode.Err, Messages.NoCommandPermission, command.toString());
            return true;
        }
        if (!(sender instanceof Player)) {
            MessagingUtil.sendMessage(sender, TextMode.Warn, Messages.PlayerOnlyCommand, command.toString());
            return true;
        }
        Player player = (Player) sender;
        Claim claim = currentClaim(player);
        if (claim == null) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.StandInAClaim);
        } else if (claim.getID() == null || claim.getID() == -1) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.UpdateGPForSubdivisionFlags);
        } else {
            listOrders.remove(player.getUniqueId());
            menu(player, claim.getID(), 0, "");
        }
        return true;
    }

    private static Claim currentClaim(Player player) {
        return GriefPrevention.instance.dataStore.getClaimAt(player.getLocation(), false,
                GriefPrevention.instance.dataStore.getPlayerData(player.getUniqueId()).lastClaim);
    }

    private static Flag localFlag(long claimId, FlagDefinition def) {
        return GPFlags.getInstance().getFlagManager().getFlags(Long.toString(claimId)).stream()
                .filter(flag -> flag.getFlagDefinition().getName().equalsIgnoreCase(def.getName()))
                .findFirst().orElse(null);
    }

    private void menu(Player player, long claimId, int requestedPage, String query) {
        Claim claim = currentClaim(player);
        // Flags set on this claim (enabled or disabled) when the dialog was opened come first,
        // then the rest, each alphabetically.
        ListOrder order = listOrders.get(player.getUniqueId());
        if (order == null || order.claimId != claimId) {
            order = new ListOrder(claimId, GPFlags.getInstance().getFlagManager().getFlags(Long.toString(claimId)).stream()
                    .map(flag -> flag.getFlagDefinition().getName().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toSet()));
            listOrders.put(player.getUniqueId(), order);
        }
        Set<String> setFlags = order.setFlags;
        List<FlagDefinition> flags = GPFlags.getInstance().getFlagManager().getFlagDefinitions().stream()
                .filter(def -> def.getFlagType().contains(FlagDefinition.FlagType.CLAIM)
                        && player.hasPermission("gpflags.flag." + def.getName())
                        && Util.canConfigureClaimFlags(player, claim, def))
                .sorted(Comparator.comparing((FlagDefinition def) -> !setFlags.contains(def.getName().toLowerCase(Locale.ROOT)))
                        .thenComparing(FlagDefinition::getName))
                .collect(Collectors.toList());
        if (flags.isEmpty()) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
            return;
        }
        String search = query.trim().toLowerCase(Locale.ROOT);
        flags = flags.stream().filter(def -> def.getName().toLowerCase(Locale.ROOT).contains(search)
                || FlagDescriptions.get(def.getName()).toLowerCase(Locale.ROOT).contains(search))
                .collect(Collectors.toList());
        int pages = Math.max(1, (flags.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button(player, claimId, iconLabel("Search", "item/spyglass"), "Search flag names and descriptions.", view -> {
            String value = view.getText("search");
            menu(player, claimId, 0, value == null ? "" : value);
        }));
        buttons.add(button(player, claimId, iconLabel("Clear search", "item/barrier"), "Show all available flags.", view -> menu(player, claimId, 0, "")));
        for (FlagDefinition def : flags.subList(page * PAGE_SIZE, Math.min(flags.size(), (page + 1) * PAGE_SIZE))) {
            Flag flag = localFlag(claimId, def);
            Component label = statusSprite(flag).append(Component.text(" " + def.getName()));
            Component lore = tooltip(FlagDescriptions.get(def.getName()));
            Map<String, String> variables = variables(def);
            if (!variables.isEmpty()) {
                lore = lore.append(Component.newline());
                for (Map.Entry<String, String> variable : variables.entrySet()) {
                    lore = lore.append(Component.newline())
                            .append(Component.text(variable.getKey(), NamedTextColor.GOLD))
                            .append(Component.text(" - " + variable.getValue(), NamedTextColor.YELLOW));
                }
            }
            lore = lore.append(Component.newline()).append(Component.newline()).append(statusText(flag));
            buttons.add(button(player, claimId, label, lore,
                    view -> {
                        if (def.getParameterType() == FlagParameterType.BOOLEAN) {
                            toggle(player, claimId, def);
                            menu(player, claimId, page, query);
                        } else edit(player, claimId, def, page, query);
                    }));
        }
        if (page > 0) buttons.add(button(player, claimId, iconLabel("Previous", "widget/page_backward"), "Go to the previous page.", view -> menu(player, claimId, page - 1, query)));
        if (page + 1 < pages) buttons.add(button(player, claimId, iconLabel("Next", "widget/page_forward"), "Go to the next page.", view -> menu(player, claimId, page + 1, query)));
        show(player, "Claim Flags · " + (page + 1) + "/" + pages,
                "Claim #" + claimId + ". " + (flags.isEmpty() ? "No matching flags. " : "Select a flag to edit. ")
                        + "Search names or descriptions, then click Search. Hover a flag for its status and description. Flags that are not set may inherit defaults or flags from a parent claim, world or server.",
                Collections.singletonList(DialogInput.text("search", Component.text("Search flags"))
                        .initial(query).maxLength(100).width(300).build()), buttons, close());
    }

    private void toggle(Player player, long claimId, FlagDefinition def) {
        Claim claim = currentClaim(player);
        if (!player.hasPermission("gpflags.flag." + def.getName()) || !Util.canConfigureClaimFlags(player, claim, def)) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
            return;
        }
        Flag local = localFlag(claimId, def);
        if (local != null) {
            // An explicit off value must be removed to restore inheritance.
            SetFlagResult result = local.getSet()
                    ? GPFlags.getInstance().getFlagManager().setFlag(Long.toString(claimId), def, false, player)
                    : GPFlags.getInstance().getFlagManager().unSetFlag(Long.toString(claimId), def);
            MessagingUtil.sendMessage(player, result.isSuccess() ? TextMode.Success : TextMode.Err,
                    result.getMessage().getMessageID(), result.getMessage().getMessageParams());
            if (result.isSuccess()) GPFlags.getInstance().getFlagManager().save();
        } else {
            new CommandSetClaimFlag().onCommand(player, Objects.requireNonNull(Bukkit.getPluginCommand("setclaimflag")),
                    "setclaimflag", new String[]{def.getName()});
        }
    }

    private static DialogInput parameterInput(FlagDefinition def, String initial) {
        FlagParameterType type = def.getParameterType();
        if (!type.getChoices().isEmpty()) {
            List<SingleOptionDialogInput.OptionEntry> options = new ArrayList<>();
            boolean known = type.getChoices().stream().anyMatch(value -> value.equalsIgnoreCase(initial));
            for (int i = 0; i < type.getChoices().size(); i++) {
                String value = type.getChoices().get(i);
                options.add(SingleOptionDialogInput.OptionEntry.create(value, Component.text(value),
                        value.equalsIgnoreCase(initial) || !known && i == 0));
            }
            return DialogInput.singleOption("parameters", Component.text(type.getLabel()), options).build();
        }
        return DialogInput.text("parameters", Component.text(type.getLabel()))
                .initial(initial).maxLength(Math.max(4096, initial.length())).build();
    }

    private void edit(Player player, long claimId, FlagDefinition def, int page, String query) {
        if (listDelimiter(def) != null) listEdit(player, claimId, def, page, query, 0);
        else edit(player, claimId, def, page, query, null);
    }

    /** Separator between entries for flags whose value is a list, or null for other flags. */
    private static String listDelimiter(FlagDefinition def) {
        // Runs its whole value as a single player command, so it is not a list.
        if (def.getName().equalsIgnoreCase("NetherPortalPlayerCommand")) return null;
        switch (def.getParameterType()) {
            case PLAYERS:
            case POTION_EFFECTS:
            case SPAWN_REASONS:
                return " ";
            case ENTITY_TYPES:
            case COMMANDS:
                return ";";
            case DOOR_TYPES:
                return ",";
            default:
                return null;
        }
    }

    private static List<String> splitList(String value, String delimiter) {
        List<String> items = new ArrayList<>();
        if (value == null) return items;
        for (String item : value.split(delimiter.equals(" ") ? " +" : java.util.regex.Pattern.quote(delimiter))) {
            item = item.trim();
            if (!item.isEmpty() && items.stream().noneMatch(item::equalsIgnoreCase)) items.add(item);
        }
        return items;
    }

    /** The stored entries. For NoEnterPlayer these are usually UUIDs, so keep them as stored. */
    private static List<String> listItems(long claimId, FlagDefinition def) {
        Flag flag = localFlag(claimId, def);
        return splitList(flag == null ? null : flag.getParameters(), listDelimiter(def));
    }

    private static String displayItem(FlagDefinition def, String item) {
        if (def.getParameterType() != FlagParameterType.PLAYERS || item.length() <= 30) return item;
        try {
            String name = Bukkit.getOfflinePlayer(UUID.fromString(item)).getName();
            return name == null ? item : name;
        } catch (IllegalArgumentException e) {
            return item;
        }
    }

    /** Saves the list through /setclaimflag so its permission and value checks still apply. */
    private void saveList(Player player, FlagDefinition def, List<String> items) {
        if (items.isEmpty()) {
            new CommandUnsetClaimFlag().onCommand(player, Objects.requireNonNull(Bukkit.getPluginCommand("unsetclaimflag")),
                    "unsetclaimflag", new String[]{def.getName()});
            return;
        }
        String joined = String.join(listDelimiter(def), items);
        List<String> args = new ArrayList<>();
        args.add(def.getName());
        args.addAll(Arrays.asList(joined.split(" +")));
        new CommandSetClaimFlag().onCommand(player, Objects.requireNonNull(Bukkit.getPluginCommand("setclaimflag")),
                "setclaimflag", args.toArray(new String[0]));
    }

    private void listEdit(Player player, long claimId, FlagDefinition def, int page, String query, int requestedListPage) {
        if (!player.hasPermission("gpflags.flag." + def.getName())
                || !Util.canConfigureClaimFlags(player, currentClaim(player), def)) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
            return;
        }
        String delimiter = listDelimiter(def);
        Flag flag = localFlag(claimId, def);
        List<String> items = listItems(claimId, def);
        int listPages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int listPage = Math.max(0, Math.min(requestedListPage, listPages - 1));

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button(player, claimId, Component.text("Add", NamedTextColor.GREEN), "Add what you typed above to the list.", view -> {
            List<String> updated = listItems(claimId, def);
            for (String item : splitList(view.getText("add"), delimiter)) {
                if (updated.stream().noneMatch(item::equalsIgnoreCase)) updated.add(item);
            }
            saveList(player, def, updated);
            listEdit(player, claimId, def, page, query, Integer.MAX_VALUE);
        }));
        if (!items.isEmpty()) buttons.add(button(player, claimId, Component.text("Clear all", NamedTextColor.RED),
                "Remove every entry from the list.", view -> confirmClear(player, claimId, def, page, query, listPage)));
        for (String item : items.subList(listPage * PAGE_SIZE, Math.min(items.size(), (listPage + 1) * PAGE_SIZE))) {
            String shown = displayItem(def, item);
            buttons.add(button(player, claimId, Component.text("✕ ", NamedTextColor.RED).append(Component.text(shown)),
                    "Remove " + shown + " from the list.", view -> {
                        List<String> updated = listItems(claimId, def);
                        updated.removeIf(item::equalsIgnoreCase);
                        saveList(player, def, updated);
                        listEdit(player, claimId, def, page, query, listPage);
                    }));
        }
        if (listPage > 0) buttons.add(button(player, claimId, iconLabel("Previous", "widget/page_backward"), "Go to the previous page.",
                view -> listEdit(player, claimId, def, page, query, listPage - 1)));
        if (listPage + 1 < listPages) buttons.add(button(player, claimId, iconLabel("Next", "widget/page_forward"), "Go to the next page.",
                view -> listEdit(player, claimId, def, page, query, listPage + 1)));
        if (flag != null && flag.getSet()) buttons.add(button(player, claimId, Component.text("Disable"),
                "Turn this flag off here, even if it is on for the world or a parent claim.", view -> {
                    if (!player.hasPermission("gpflags.flag." + def.getName())
                            || !Util.canConfigureClaimFlags(player, currentClaim(player), def)) {
                        MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
                        return;
                    }
                    SetFlagResult result = GPFlags.getInstance().getFlagManager()
                            .setFlag(Long.toString(claimId), def, false, player);
                    MessagingUtil.sendMessage(player, result.isSuccess() ? TextMode.Success : TextMode.Err,
                            result.getMessage().getMessageID(), result.getMessage().getMessageParams());
                    if (result.isSuccess()) GPFlags.getInstance().getFlagManager().save();
                    menu(player, claimId, page, query);
                }));

        String count = items.isEmpty() ? "The list is empty." : items.size() == 1 ? "1 entry." : items.size() + " entries.";
        show(player, def.getName() + (listPages > 1 ? " · " + (listPage + 1) + "/" + listPages : ""),
                parameterHint(def) + " " + count + " Changes save right away.",
                Collections.singletonList(DialogInput.text("add", Component.text("Add: " + def.getParameterType().getLabel()))
                        .initial("").maxLength(4096).build()),
                buttons, button(player, claimId, "Done", view -> menu(player, claimId, page, query)));
    }

    private void confirmClear(Player player, long claimId, FlagDefinition def, int page, String query, int listPage) {
        int size = listItems(claimId, def).size();
        List<ActionButton> buttons = Collections.singletonList(button(player, claimId, Component.text("Clear all", NamedTextColor.RED), (String) null, view -> {
            saveList(player, def, new ArrayList<>());
            listEdit(player, claimId, def, page, query, 0);
        }));
        show(player, "Clear " + def.getName() + "?",
                "This removes all " + size + (size == 1 ? " entry" : " entries") + " and removes the flag from this claim. This can't be undone.",
                Collections.emptyList(), buttons,
                button(player, claimId, "Cancel", view -> listEdit(player, claimId, def, page, query, listPage)));
    }

    private void edit(Player player, long claimId, FlagDefinition def, int page, String query, String submitted) {
        if (!player.hasPermission("gpflags.flag." + def.getName())
                || !Util.canConfigureClaimFlags(player, currentClaim(player), def)) {
            MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
            return;
        }
        Flag flag = localFlag(claimId, def);
        String initial = submitted != null ? submitted : flag == null ? "" : flag.getFriendlyParameters();
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button(player, claimId, "Save", view -> {
            String value = view.getText("parameters");
            List<String> args = new ArrayList<>();
            args.add(def.getName());
            if (value != null && !value.trim().isEmpty()) args.addAll(Arrays.asList(value.trim().split(" +")));
            boolean handled = new CommandSetClaimFlag().onCommand(player,
                    Objects.requireNonNull(Bukkit.getPluginCommand("setclaimflag")),
                    "setclaimflag", args.toArray(new String[0]));
            if (!handled) {
                player.sendMessage("Usage: /setclaimflag " + def.getName() + " <" + def.getParameterType().getLabel() + ">");
                edit(player, claimId, def, page, query, value == null ? "" : value);
            }
        }));
        if (flag == null || flag.getSet()) buttons.add(button(player, claimId, Component.text("Disable"),
                "Turn this flag off here, even if it is on for the world or a parent claim.", view -> {
            // Recheck flag authority at click time, as with the set/unset commands.
            if (!player.hasPermission("gpflags.flag." + def.getName())
                    || !Util.canConfigureClaimFlags(player, currentClaim(player), def)) {
                MessagingUtil.sendMessage(player, TextMode.Err, Messages.NotYourClaim);
                return;
            }
            SetFlagResult result = GPFlags.getInstance().getFlagManager()
                    .setFlag(Long.toString(claimId), def, false, player);
            MessagingUtil.sendMessage(player, result.isSuccess() ? TextMode.Success : TextMode.Err,
                    result.getMessage().getMessageID(), result.getMessage().getMessageParams());
            if (result.isSuccess()) GPFlags.getInstance().getFlagManager().save();
            menu(player, claimId, page, query);
        }));
        if (flag != null) buttons.add(button(player, claimId, Component.text("Remove"),
                "Clear this flag so the claim goes back to the default.", view -> {
            new CommandUnsetClaimFlag().onCommand(player, Objects.requireNonNull(Bukkit.getPluginCommand("unsetclaimflag")),
                    "unsetclaimflag", new String[]{def.getName()});
            menu(player, claimId, page, query);
        }));
        show(player, def.getName(), parameterHint(def),
                Collections.singletonList(parameterInput(def, initial)), buttons,
                button(player, claimId, "Cancel", view -> menu(player, claimId, page, query)));
    }

    /** Placeholders the flag replaces in its value, with what each one becomes. */
    private static Map<String, String> variables(FlagDefinition def) {
        String name = def.getName().toLowerCase(Locale.ROOT);
        Map<String, String> variables = new LinkedHashMap<>();
        boolean message = name.equals("entermessage") || name.equals("exitmessage")
                || name.equals("enteractionbar") || name.equals("exitactionbar");
        boolean command = name.startsWith("entercommand") || name.startsWith("exitcommand")
                || name.equals("enterplayercommand") || name.equals("exitplayercommand");
        boolean portal = name.equals("netherportalconsolecommand");
        if (message || command) variables.put("%owner%", "Claim owner's name");
        if (message || command || portal) variables.put("%name%", "Player's name");
        if (command || portal) variables.put("%uuid%", "Player's UUID");
        return variables;
    }

    /** Tells the player what to put in the edit field for this flag. */
    private static String parameterHint(FlagDefinition def) {
        switch (def.getName().toLowerCase(Locale.ROOT)) {
            case "buyaccesstrust": return "Enter the price players pay to get access trust in this claim.";
            case "buybuildtrust": return "Enter the price players pay to get build trust in this claim.";
            case "buycontainertrust": return "Enter the price players pay to get container trust in this claim.";
            case "buysubclaim": return "Enter the price players pay to buy this subclaim.";
            case "healthregen": return "Enter how much health players regenerate in this area.";
            case "entermessage": return "Enter the message players see when they enter this area. Use %name% for the player and %owner% for the claim owner.";
            case "exitmessage": return "Enter the message players see when they leave this area. Use %name% for the player and %owner% for the claim owner.";
            case "enteractionbar": return "Enter the text shown above the hotbar when players enter this area. Use %name% for the player and %owner% for the claim owner.";
            case "exitactionbar": return "Enter the text shown above the hotbar when players leave this area. Use %name% for the player and %owner% for the claim owner.";
            case "notifyenter": return "Enter a name for this area. You will be told when a player enters it. Leave blank to use the claim ID.";
            case "notifyexit": return "Enter a name for this area. You will be told when a player leaves it. Leave blank to use the claim ID.";
            case "commandblacklist": return "Enter the commands to block in this area, separated by semicolons (;).";
            case "commandwhitelist": return "Enter the only commands allowed in this area, separated by semicolons (;).";
            case "netherportalplayercommand": return "Enter the command players run when they step through a nether portal here, without the slash.";
            case "noenterplayer": return "Enter the names of players to keep out, separated by spaces.";
            case "changebiome": return "Enter a biome, like plains or minecraft:plains.";
            case "respawnlocation": return "Enter where players respawn after dying here: world x y z, optionally followed by yaw and pitch.";
            case "trappeddestination": return "Enter where /trapped sends players: world x y z, using whole numbers.";
            case "nomobspawnstype": return "Enter the mobs to stop spawning, separated by semicolons, like zombie;skeleton.";
            case "noopendoors": return "Enter which to protect: doors, trapdoors or gates. Separate more than one with commas.";
            case "nopotioneffects": return "Enter the potion effects to remove, separated by spaces, or all.";
            case "spawnreasonwhitelist": return "Enter the spawn reasons to allow, separated by spaces, like natural spawner.";
            case "spleefarena": return "Enter the surface block, the marker block and the height, separated by spaces.";
            default: break;
        }
        switch (def.getParameterType()) {
            case COMMANDS: return "Enter the commands to run, separated by semicolons (;). Use %name% for the player and %uuid% for their UUID.";
            case TIME: return "Choose the time of day players see in this area.";
            case WEATHER: return "Choose the weather players see in this area.";
            case GAME_MODE: return "Choose the game mode players have in this area.";
            default: return "Enter " + def.getParameterType().getLabel().toLowerCase(Locale.ROOT) + ".";
        }
    }

    private ActionButton button(Player player, long claimId, String label, Consumer<DialogResponseView> action) {
        return button(player, claimId, label, null, action);
    }

    private ActionButton button(Player player, long claimId, String label, String lore, Consumer<DialogResponseView> action) {
        return button(player, claimId, Component.text(label), lore, action);
    }

    private ActionButton button(Player player, long claimId, Component label, String lore, Consumer<DialogResponseView> action) {
        return button(player, claimId, label, lore == null ? null : tooltip(lore), action);
    }

    private ActionButton button(Player player, long claimId, Component label, Component lore, Consumer<DialogResponseView> action) {
        return ActionButton.create(label, lore, 150, DialogAction.customClick((view, audience) -> {
            if (!player.equals(audience)) return;
            Bukkit.getScheduler().runTask(GPFlags.getInstance(), () -> {
                if (!player.isOnline()) return;
                Claim claim = currentClaim(player);
                if (!player.hasPermission("gpflags.command.setclaimflag") || claim == null
                        || !Objects.equals(claim.getID(), claimId)) {
                    player.sendMessage(Component.text("This dialog has expired. Open /claimflags in the claim again."));
                    return;
                }
                action.accept(view);
            });
        }, ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build()));
    }

    private static Component statusSprite(Flag flag) {
        String item = flag == null ? "gray_dye" : flag.getSet() ? "lime_dye" : "red_dye";
        return itemSprite(item);
    }

    private static Component statusText(Flag flag) {
        if (flag == null) return Component.text("Not set", NamedTextColor.GRAY);
        if (!flag.getSet()) return Component.text("Disabled", NamedTextColor.RED);
        Component status = Component.text("Enabled", NamedTextColor.GREEN);
        String value = flag.getFriendlyParameters();
        if (value == null || value.isBlank()) return status;
        return status.append(Component.text(": ", NamedTextColor.GREEN)).append(Component.text(value, NamedTextColor.WHITE));
    }

    private static Component iconLabel(String label, String sprite) {
        Component icon = sprite.startsWith("item/") ? itemSprite(sprite.substring(5))
                : Component.object(ObjectContents.sprite(Key.key("minecraft:gui"), Key.key("minecraft:" + sprite)));
        return icon.append(Component.text(" " + label));
    }

    private static Component itemSprite(String item) {
        // Item sprites moved to their own atlas in Minecraft 1.21.11.
        String[] version = Bukkit.getMinecraftVersion().split("\\.");
        int major = Integer.parseInt(version[0]);
        int minor = Integer.parseInt(version[1]);
        int patch = version.length > 2 ? Integer.parseInt(version[2]) : 0;
        boolean itemsAtlas = major > 1 || minor > 21 || minor == 21 && patch >= 11;
        return Component.object(ObjectContents.sprite(Key.key(itemsAtlas ? "minecraft:items" : "minecraft:blocks"),
                Key.key("minecraft:item/" + item)));
    }

    /** The client wraps tooltips to its own width, so no manual line breaks are needed. */
    private static Component tooltip(String description) {
        return Component.text(description);
    }

    private static ActionButton close() {
        return ActionButton.create(Component.text("Close"), null, 150, null);
    }

    private static void show(Player player, String title, String description, List<DialogInput> inputs,
                             List<ActionButton> buttons, ActionButton exit) {
        player.showDialog(Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text(title)).pause(false).canCloseWithEscape(true)
                        .body(Collections.singletonList(DialogBody.plainMessage(Component.text(description), 350)))
                        .inputs(inputs).build())
                .type(DialogType.multiAction(buttons, exit, 2))));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Collections.emptyList();
    }
}
