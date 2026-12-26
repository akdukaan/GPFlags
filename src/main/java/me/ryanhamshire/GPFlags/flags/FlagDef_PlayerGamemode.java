package me.ryanhamshire.GPFlags.flags;


import me.ryanhamshire.GPFlags.*;
import me.ryanhamshire.GPFlags.util.MessagingUtil;
import me.ryanhamshire.GPFlags.util.Util;
import me.ryanhamshire.GriefPrevention.Claim;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.Nullable;

public class FlagDef_PlayerGamemode extends PlayerMovementFlagDefinition implements Listener {

    public FlagDef_PlayerGamemode(FlagManager manager, GPFlags plugin) {
        super(manager, plugin);
    }

    @Override
    public FlagParameterType getParameterType() {
        return FlagParameterType.GAME_MODE;
    }

    @Override
    public void onChangeClaim(Player player, Location lastLocation, Location to, Claim claimFrom, Claim claimTo, @Nullable Flag flagFrom, @Nullable Flag flagTo) {
        WorldSettings settings = this.settingsManager.get(player.getWorld());

        if (Util.shouldBypass(player, claimTo, "gpflags.bypass." + this.getName())) return;

        if (flagTo == null) { // moving from something to null

            String defaultGamemode = settings.worldGamemodeDefault;
            changeGamemode(player, defaultGamemode, true);

            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                // They may have been flying, so put them on the ground if the fall would hurt.
                // Use the location they're moving to, since they haven't left the claim yet.
                Location ground = to.clone();
                ground.setY(FlightManager.getFloor(to.getBlock().getRelative(BlockFace.DOWN)).getY() + 1);
                if (to.getY() - ground.getY() > 3) {
                    player.teleport(ground);
                }
            }
            return;
        }
        // Moving from either null to something OR something to something
        String newGamemode = flagTo.parameters;
        String oldGamemode = player.getGameMode().toString();
        if (newGamemode.equalsIgnoreCase(oldGamemode)) return;
        changeGamemode(player, newGamemode, true);
    }

    public void changeGamemode(Player player, String gamemode, boolean sendMessage) {
        player.setGameMode(GameMode.valueOf(gamemode.toUpperCase()));
        if (sendMessage) {
            MessagingUtil.sendMessage(player, TextMode.Warn, Messages.PlayerGamemode, gamemode);
        }
    }

    @Override
    public SetFlagResult validateParameters(String parameters, CommandSender sender) {
        if (parameters.isEmpty()) {
            return new SetFlagResult(false, new MessageSpecifier(Messages.PlayerGamemodeRequired));
        }
        if (!parameters.equalsIgnoreCase("survival") && !parameters.equalsIgnoreCase("creative") &&
                !parameters.equalsIgnoreCase("adventure") && !parameters.equalsIgnoreCase("spectator")) {
            return new SetFlagResult(false, new MessageSpecifier(Messages.PlayerGamemodeRequired));
        }
        return new SetFlagResult(true, this.getSetMessage(parameters));
    }

    @Override
    public String getName() {
        return "PlayerGamemode";
    }

    @Override
    public MessageSpecifier getSetMessage(String parameters) {
        return new MessageSpecifier(Messages.PlayerGamemodeSet, parameters);
    }

    @Override
    public MessageSpecifier getUnSetMessage() {
        return new MessageSpecifier(Messages.PlayerGamemodeUnSet);
    }

}
