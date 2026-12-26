package me.ryanhamshire.GPFlags.flags;

import me.ryanhamshire.GPFlags.*;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.events.ClaimDeletedEvent;
import org.bukkit.Chunk;
import org.bukkit.event.EventHandler;

import java.util.*;

public class FlagDef_KeepLoaded extends FlagDefinition {

    public FlagDef_KeepLoaded(FlagManager manager, GPFlags plugin) {
        super(manager, plugin);
    }

    @Override
    public void onFlagSet(Claim claim, String string) {
        ArrayList<Chunk> chunks = claim.getChunks();
        for (Chunk chunk : chunks) {
            chunk.setForceLoaded(true);
            chunk.load(true);
        }
    }

    @Override
    public void onFlagUnset(Claim claim) {
        ArrayList<Chunk> chunks = claim.getChunks();
        for (Chunk chunk : chunks) {
            chunk.setForceLoaded(false);
        }
    }

    @EventHandler
    public void onClaimDelete(ClaimDeletedEvent event) {
        // Force-loaded chunks are saved with the world, so they'd stay loaded forever
        Flag flag = plugin.getFlagManager().getRawClaimFlag(event.getClaim(), "keeploaded");
        if (flag != null && flag.getSet()) onFlagUnset(event.getClaim());
    }

    @Override
    public String getName() {
        return "KeepLoaded";
    }

    @Override
    public MessageSpecifier getSetMessage(String parameters) {
        return new MessageSpecifier(Messages.EnableKeepLoaded);
    }

    @Override
    public MessageSpecifier getUnSetMessage() {
        return new MessageSpecifier(Messages.DisableKeepLoaded);
    }

    @Override
    public List<FlagType> getFlagType() {
        return Collections.singletonList(FlagType.CLAIM);
    }

}
