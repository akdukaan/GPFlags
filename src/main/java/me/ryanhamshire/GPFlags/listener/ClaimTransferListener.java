package me.ryanhamshire.GPFlags.listener;


import me.ryanhamshire.GPFlags.GPFlags;
import me.ryanhamshire.GPFlags.WorldSettings;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.events.ClaimTransferEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;


public class ClaimTransferListener implements Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onTransferClaim(ClaimTransferEvent event) {
        Claim claim = event.getClaim();
        if (claim.isAdminClaim()) return;
        if (event.getNewOwner() == null) return;

        WorldSettings settings = GPFlags.getInstance().getWorldSettingsManager().get(claim.getLesserBoundaryCorner().getWorld());
        if (!settings.clearFlagsOnTransferClaim) return;
        GPFlags.getInstance().getFlagManager().clearFlags(claim);
    }
}
