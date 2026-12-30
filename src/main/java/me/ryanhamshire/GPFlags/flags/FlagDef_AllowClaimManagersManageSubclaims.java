package me.ryanhamshire.GPFlags.flags;

import me.ryanhamshire.GPFlags.Flag;
import me.ryanhamshire.GPFlags.FlagManager;
import me.ryanhamshire.GPFlags.GPFlags;
import me.ryanhamshire.GPFlags.MessageSpecifier;
import me.ryanhamshire.GPFlags.Messages;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.ClaimPermission;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.PlayerData;
import me.ryanhamshire.GriefPrevention.ShovelMode;
import me.ryanhamshire.GriefPrevention.events.ClaimPermissionCheckEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

public class FlagDef_AllowClaimManagersManageSubclaims extends FlagDefinition {

    private static final int SHOVEL_REACH = 100;
    private static final Method GRIEF_PREVENTION_TARGET = resolveGriefPreventionTarget();

    public FlagDef_AllowClaimManagersManageSubclaims(FlagManager manager, GPFlags plugin) {
        super(manager, plugin);
        if (GRIEF_PREVENTION_TARGET == null) {
            plugin.getLogger().warning("GriefPrevention's shovel targeting method is unavailable. "
                    + "Claim managers must click blocks directly when creating subclaims.");
        }
    }

    @Override
    public String getName() {
        return FlagManager.CLAIM_MANAGER_MANAGE_SUBCLAIMS_FLAG;
    }

    @Override
    public MessageSpecifier getSetMessage(String parameters) {
        return new MessageSpecifier(Messages.EnabledAllowClaimManagersManageSubclaims);
    }

    @Override
    public MessageSpecifier getUnSetMessage() {
        return new MessageSpecifier(Messages.DisabledAllowClaimManagersManageSubclaims);
    }

    @Override
    public List<FlagType> getFlagType() {
        return Arrays.asList(FlagType.CLAIM, FlagType.DEFAULT);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClaimPermissionCheck(ClaimPermissionCheckEvent event) {
        if (event.getDenialReason() == null) return;

        Player player = event.getCheckedPlayer();
        if (player == null) return;

        Claim claim = event.getClaim();
        ClaimPermission requiredPermission = event.getRequiredPermission();

        if (claim.parent != null) {
            if (requiredPermission != ClaimPermission.Edit && requiredPermission != ClaimPermission.Manage) return;
            if (requiredPermission == ClaimPermission.Edit && claim.siegeData != null) return;
            if (!hasFlag(claim) || !hasParentManageTrust(claim, player)) return;

            event.setDenialReason(null);
            return;
        }

        if (requiredPermission != ClaimPermission.Edit) return;
        if (!(event.getTriggeringEvent() instanceof PlayerInteractEvent)) return;

        PlayerInteractEvent interactEvent = (PlayerInteractEvent) event.getTriggeringEvent();
        Action action = interactEvent.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) return;

        PlayerData playerData = GriefPrevention.instance.dataStore.getPlayerData(player.getUniqueId());
        if (playerData.shovelMode != ShovelMode.Subdivide) return;
        if (playerData.lastShovelLocation != null && playerData.claimSubdividing != claim) return;

        Block targetBlock = action == Action.RIGHT_CLICK_AIR
                ? getRangedShovelTarget(player)
                : interactEvent.getClickedBlock();
        if (targetBlock == null || isClaimCorner(claim, targetBlock.getLocation())) return;
        if (claim.siegeData != null) return;
        if (!hasFlag(claim) || !hasManageTrust(claim, player)) return;

        event.setDenialReason(null);
    }

    private static Block getRangedShovelTarget(Player player) {
        if (GRIEF_PREVENTION_TARGET == null) return null;
        try {
            Block target = (Block) GRIEF_PREVENTION_TARGET.invoke(null, player, SHOVEL_REACH);
            return target == null || target.getType() == Material.AIR ? null : target;
        } catch (ReflectiveOperationException e) {
            // Keep GriefPrevention's denial when we cannot verify the target against the parent corners.
            return null;
        }
    }

    private static Method resolveGriefPreventionTarget() {
        // The shovel uses a package-private method, which the permission event does not expose.
        try {
            Class<?> handler = Class.forName("me.ryanhamshire.GriefPrevention.PlayerEventHandler", false,
                    GriefPrevention.class.getClassLoader());
            Method method = handler.getDeclaredMethod("getTargetBlock", Player.class, int.class);
            if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == Block.class
                    && method.trySetAccessible()) {
                return method;
            }
        } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
            // Other claim tool interactions work without the ranged targeting method.
        }
        return null;
    }

    private boolean hasFlag(Claim claim) {
        Location location = claim.getLesserBoundaryCorner();
        if (location == null || location.getWorld() == null) return false;
        Flag flag = getEffectiveFlag(claim, location.getWorld());
        return flag != null;
    }

    private boolean hasParentManageTrust(Claim claim, Player player) {
        return claim.parent != null && hasManageTrust(claim.parent, player);
    }

    private boolean hasManageTrust(Claim claim, Player player) {
        return claim.checkPermission(player, ClaimPermission.Manage, null) == null;
    }

    private boolean isClaimCorner(Claim claim, Location location) {
        Location lesser = claim.getLesserBoundaryCorner();
        Location greater = claim.getGreaterBoundaryCorner();
        boolean xCorner = location.getBlockX() == lesser.getBlockX() || location.getBlockX() == greater.getBlockX();
        boolean zCorner = location.getBlockZ() == lesser.getBlockZ() || location.getBlockZ() == greater.getBlockZ();
        return xCorner && zCorner;
    }
}
