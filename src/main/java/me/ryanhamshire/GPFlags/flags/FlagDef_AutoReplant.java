package me.ryanhamshire.GPFlags.flags;

import me.ryanhamshire.GPFlags.Flag;
import me.ryanhamshire.GPFlags.FlagManager;
import me.ryanhamshire.GPFlags.GPFlags;
import me.ryanhamshire.GPFlags.MessageSpecifier;
import me.ryanhamshire.GPFlags.Messages;
import me.ryanhamshire.GPFlags.TextMode;
import me.ryanhamshire.GPFlags.util.MessagingUtil;
import me.ryanhamshire.GPFlags.util.Util;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.events.ClaimPermissionCheckEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.CaveVinesPlant;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Lets anyone harvest ripe crops in the claim and replants what they harvest.
 * Plants that aren't ripe can't be broken, except by sneaking players with build trust.
 */
public class FlagDef_AutoReplant extends FlagDefinition {

    private enum Plant {
        /** Broken when fully grown, then reset to a seedling */
        SEEDED,
        /** Grows in a column. Everything except the base can be broken. */
        COLUMN_UP,
        COLUMN_DOWN,
        /** Grown by a stem, which is what regrows it */
        FRUIT,
        STEM,
        /** Picked by right-clicking, never broken */
        BERRIES
    }

    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};

    // Seed item for each block that is waiting to be replanted
    private final Map<Location, Material> replanting = new HashMap<>();

    public FlagDef_AutoReplant(FlagManager manager, GPFlags plugin) {
        super(manager, plugin);
    }

    // Let players without trust harvest
    @EventHandler
    public void onClaimPermissionCheck(ClaimPermissionCheckEvent event) {
        if (event.getDenialReason() == null) return;
        Event trigger = event.getTriggeringEvent();

        if (trigger instanceof BlockBreakEvent) {
            Block block = ((BlockBreakEvent) trigger).getBlock();
            Plant plant = getPlant(block);
            if (plant == null || !isFlagged(block)) return;

            if (isBreakable(block, plant)) {
                event.setDenialReason(null);
            } else {
                Messages message = plant == Plant.BERRIES ? Messages.AutoReplantPickBerries : Messages.AutoReplantNotRipe;
                event.setDenialReason(() -> plugin.getFlagsDataStore().getMessage(message));
            }
        } else if (trigger instanceof PlayerInteractEvent) {
            PlayerInteractEvent interactEvent = (PlayerInteractEvent) trigger;
            if (interactEvent.getAction() != Action.RIGHT_CLICK_BLOCK) return;
            // Sneaking uses the held item on the plant instead of picking the berries
            if (interactEvent.getPlayer().isSneaking()) return;
            Block block = interactEvent.getClickedBlock();
            if (block == null || !hasRipeBerries(block) || !isFlagged(block)) return;

            event.setDenialReason(null);
        }
    }

    // Hold trusted players to the same rules, so they don't break seedlings by accident
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Plant plant = getPlant(block);
        if (plant == null || isBreakable(block, plant)) return;
        if (!isFlagged(block)) return;

        Player player = event.getPlayer();
        if (isRemovingPlants(player, block)) return;

        event.setCancelled(true);
        Messages message = plant == Plant.BERRIES ? Messages.AutoReplantPickBerries : Messages.AutoReplantNotRipe;
        MessagingUtil.sendMessage(player, TextMode.Warn, message);
        if (canBuild(player, block)) {
            MessagingUtil.sendMessage(player, TextMode.Info, Messages.AutoReplantSneakToBreak);
        }
    }

    // Sweet berries can be picked early for a smaller harvest
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.useInteractedBlock() == Event.Result.DENY) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.SWEET_BERRY_BUSH) return;
        Ageable bush = (Ageable) block.getBlockData();
        if (bush.getAge() < 2 || bush.getAge() == bush.getMaximumAge()) return;
        // Bone meal grows the bush instead of picking it
        if (event.getMaterial() == Material.BONE_MEAL) return;
        if (!isFlagged(block) || isRemovingPlants(event.getPlayer(), block)) return;

        event.setUseInteractedBlock(Event.Result.DENY);
        MessagingUtil.sendMessage(event.getPlayer(), TextMode.Warn, Messages.AutoReplantNotRipe);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (getPlant(block) != Plant.SEEDED || !isFlagged(block)) return;
        if (isRemovingPlants(event.getPlayer(), block)) return;

        Ageable seedling = (Ageable) block.getBlockData();
        seedling.setAge(0);
        Location location = block.getLocation();
        replanting.put(location, getSeed(block.getType()));

        // The block is only removed after this event
        Bukkit.getScheduler().runTask(plugin, () -> {
            replanting.remove(location);
            if (block.getType() == Material.AIR) block.setBlockData(seedling);
        });
    }

    // Pay for the replanted crop with a seed from its drops
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent event) {
        Material seed = replanting.get(event.getBlock().getLocation());
        if (seed == null) return;

        Iterator<Item> items = event.getItems().iterator();
        while (items.hasNext()) {
            Item item = items.next();
            ItemStack stack = item.getItemStack();
            if (stack.getType() != seed) continue;
            if (stack.getAmount() > 1) {
                stack.setAmount(stack.getAmount() - 1);
                item.setItemStack(stack);
            } else {
                items.remove();
            }
            return;
        }
    }

    private boolean isFlagged(Block block) {
        Flag flag = this.getFlagInstanceAtLocation(block.getLocation(), null);
        return flag != null;
    }

    private boolean isRemovingPlants(Player player, Block block) {
        return player.isSneaking() && canBuild(player, block);
    }

    private boolean canBuild(Player player, Block block) {
        Claim claim = GriefPrevention.instance.dataStore.getClaimAt(block.getLocation(), false, null);
        return claim == null || Util.canBuild(claim, player);
    }

    // Matched by name because some of these don't exist on older servers
    private static Plant getPlant(Block block) {
        switch (block.getType().name()) {
            case "WHEAT":
            case "CARROTS":
            case "POTATOES":
            case "BEETROOTS":
            case "NETHER_WART":
            case "COCOA":
                return Plant.SEEDED;
            case "SUGAR_CANE":
            case "CACTUS":
            case "BAMBOO":
            case "BAMBOO_SAPLING":
            case "KELP":
            case "KELP_PLANT":
            case "TWISTING_VINES":
            case "TWISTING_VINES_PLANT":
                return Plant.COLUMN_UP;
            case "WEEPING_VINES":
            case "WEEPING_VINES_PLANT":
                return Plant.COLUMN_DOWN;
            case "MELON":
            case "PUMPKIN":
                // Ones that were placed by hand are just blocks
                return isAttachedToStem(block) ? Plant.FRUIT : null;
            case "MELON_STEM":
            case "PUMPKIN_STEM":
            case "ATTACHED_MELON_STEM":
            case "ATTACHED_PUMPKIN_STEM":
                return Plant.STEM;
            case "SWEET_BERRY_BUSH":
            case "CAVE_VINES":
            case "CAVE_VINES_PLANT":
                return Plant.BERRIES;
            default:
                return null;
        }
    }

    private static Material getSeed(Material crop) {
        switch (crop) {
            case WHEAT:
                return Material.WHEAT_SEEDS;
            case CARROTS:
                return Material.CARROT;
            case POTATOES:
                return Material.POTATO;
            case BEETROOTS:
                return Material.BEETROOT_SEEDS;
            case COCOA:
                return Material.COCOA_BEANS;
            default:
                return crop; // Nether wart is its own seed
        }
    }

    private static boolean isBreakable(Block block, Plant plant) {
        switch (plant) {
            case SEEDED:
                Ageable crop = (Ageable) block.getBlockData();
                return crop.getAge() == crop.getMaximumAge();
            case COLUMN_UP:
                return getPlant(block.getRelative(BlockFace.DOWN)) == plant;
            case COLUMN_DOWN:
                return getPlant(block.getRelative(BlockFace.UP)) == plant;
            case FRUIT:
                return true;
            default:
                return false;
        }
    }

    private static boolean isAttachedToStem(Block fruit) {
        Material stem = fruit.getType() == Material.MELON ? Material.ATTACHED_MELON_STEM : Material.ATTACHED_PUMPKIN_STEM;
        for (BlockFace side : SIDES) {
            Block neighbor = fruit.getRelative(side);
            if (neighbor.getType() != stem) continue;
            if (((Directional) neighbor.getBlockData()).getFacing() == side.getOppositeFace()) return true;
        }
        return false;
    }

    private static boolean hasRipeBerries(Block block) {
        if (getPlant(block) != Plant.BERRIES) return false;
        BlockData data = block.getBlockData();
        if (block.getType() == Material.SWEET_BERRY_BUSH) {
            Ageable bush = (Ageable) data;
            return bush.getAge() == bush.getMaximumAge();
        }
        return ((CaveVinesPlant) data).isBerries();
    }

    @Override
    public String getName() {
        return "AutoReplant";
    }

    @Override
    public MessageSpecifier getSetMessage(String parameters) {
        return new MessageSpecifier(Messages.EnableAutoReplant);
    }

    @Override
    public MessageSpecifier getUnSetMessage() {
        return new MessageSpecifier(Messages.DisableAutoReplant);
    }

    @Override
    public List<FlagType> getFlagType() {
        return Arrays.asList(FlagType.CLAIM, FlagType.DEFAULT);
    }

}
