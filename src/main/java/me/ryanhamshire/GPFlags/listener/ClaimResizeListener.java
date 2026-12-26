package me.ryanhamshire.GPFlags.listener;

import me.ryanhamshire.GPFlags.Flag;
import me.ryanhamshire.GPFlags.FlagManager;
import me.ryanhamshire.GPFlags.GPFlags;
import me.ryanhamshire.GPFlags.ClaimContextTracker;
import me.ryanhamshire.GPFlags.flags.FlagDef_ChangeBiome;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.events.ClaimResizeEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public class ClaimResizeListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onClaimResize(ClaimResizeEvent event) {
        Claim claim = event.getFrom();
        World world = claim.getGreaterBoundaryCorner().getWorld();

        // GriefPrevention fires this event before checking whether the resize overlaps another claim,
        // so the event's "to" claim can describe a resize that never happens. Instead of trusting it,
        // re-check where everyone in the world actually is a tick later, once the resize has been
        // applied (or rejected).
        ClaimContextTracker.syncWorldLater(world, 1);

        // Flags that act on the claim's area need to be moved to the new boundaries
        FlagManager manager = GPFlags.getInstance().getFlagManager();
        Flag keepLoadedFlag = manager.getRawClaimFlag(claim, "keeploaded");
        Flag changeBiomeFlag = manager.getRawClaimFlag(claim, "changebiome");
        boolean keepLoaded = keepLoadedFlag != null && keepLoadedFlag.getSet();
        boolean changeBiome = changeBiomeFlag != null && changeBiomeFlag.getSet();
        if (!keepLoaded && !changeBiome) return;

        // Release the old chunks now, while the claim still has its old boundaries
        if (keepLoaded) keepLoadedFlag.getFlagDefinition().onFlagUnset(claim);

        Location oldLesser = claim.getLesserBoundaryCorner();
        Location oldGreater = claim.getGreaterBoundaryCorner();
        Bukkit.getScheduler().runTaskLater(GPFlags.getInstance(), () -> {
            // GriefPrevention updates the existing claim's boundaries, or leaves them if the resize was rejected
            if (keepLoaded) keepLoadedFlag.getFlagDefinition().onFlagSet(claim, keepLoadedFlag.getParameters());

            boolean resized = !oldLesser.equals(claim.getLesserBoundaryCorner())
                    || !oldGreater.equals(claim.getGreaterBoundaryCorner());
            if (changeBiome && resized) {
                ((FlagDef_ChangeBiome) changeBiomeFlag.getFlagDefinition()).changeBiome(
                        Bukkit.getConsoleSender(), claim, changeBiomeFlag.getParameters());
            }
        }, 1);
    }
}
