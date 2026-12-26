package me.ryanhamshire.GPFlags.commands;

import me.ryanhamshire.GPFlags.*;
import me.ryanhamshire.GPFlags.flags.FlagDefinition;
import me.ryanhamshire.GPFlags.util.MessagingUtil;
import me.ryanhamshire.GPFlags.util.Util;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Vector;

public class CommandBulkSetFlag implements TabExecutor {

    @Override
    public boolean onCommand(@NotNull CommandSender commandSender, @NotNull Command command, @NotNull String s, @NotNull String[] args) {
        // Check perms
        if (!commandSender.hasPermission("gpflags.command.bulksetflag")) {
            MessagingUtil.sendMessage(commandSender, TextMode.Err, Messages.NoCommandPermission, command.toString());
            return true;
        }

        // Check that they provided a player and flag
        if (args.length < 2) return false;
        String playerName = args[0];
        String flagName = args[1];

        // If they provided a nonexisting flag, show them the options
        GPFlags gpflags = GPFlags.getInstance();
        FlagDefinition def = gpflags.getFlagManager().getFlagDefinitionByName(flagName);
        if (def == null) {
            MessagingUtil.sendMessage(commandSender, TextMode.Warn, Messages.InvalidFlagDefName, Util.getAvailableFlags(commandSender));
            return true;
        }

        // Check that the flag can be used in claims
        if (!def.getFlagType().contains(FlagDefinition.FlagType.CLAIM)) {
            MessagingUtil.sendMessage(commandSender, TextMode.Err, Messages.NoFlagInClaim);
            return true;
        }

        // Changing the biome rewrites every block in a claim, so it has to be done one claim at a time
        if (def.getName().equalsIgnoreCase("ChangeBiome")) {
            MessagingUtil.sendMessage(commandSender, "<red>ChangeBiome can't be set in bulk. Use /setclaimflag in each claim instead.");
            return true;
        }

        String[] params = new String[args.length - 2];
        System.arraycopy(args, 2, params, 0, args.length - 2);

        OfflinePlayer player = Bukkit.getOfflinePlayer(playerName);
        Vector<Claim> playerClaims = GriefPrevention.instance.dataStore.getPlayerData(player.getUniqueId()).getClaims();
        for (Claim claim : playerClaims) {
            SetFlagResult result = gpflags.getFlagManager().setFlag(claim.getID().toString(), def, true, commandSender, params);
            String color = result.isSuccess() ? TextMode.Success : TextMode.Err;
            MessagingUtil.sendMessage(commandSender, color, result.getMessage().getMessageID(), result.getMessage().getMessageParams());
            if (result.isSuccess()) gpflags.getFlagManager().save();
        }

        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender commandSender, @NotNull Command command, @NotNull String s, @NotNull String[] args) {
        if (args.length == 2) {
            List<String> flags = Util.flagTab(commandSender, args[1]);
            flags.removeIf(flag -> flag.equalsIgnoreCase("ChangeBiome"));
            return flags;
        } else if (args.length >= 3) {
            return Util.paramTab(commandSender, Arrays.copyOfRange(args, 1, args.length));
        }
        return null;
    }
}
