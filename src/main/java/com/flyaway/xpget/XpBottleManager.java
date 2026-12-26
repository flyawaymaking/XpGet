package com.flyaway.xpget;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class XpBottleManager {
    private final XpGetPlugin plugin;
    public final int EXP_PER_BOTTLE;

    public XpBottleManager(XpGetPlugin plugin, int expPerBottle) {
        this.plugin = plugin;
        this.EXP_PER_BOTTLE = expPerBottle;
    }

    /**
     * The plain empty bottles, one amount per stack in slot order, and the experience bottles that fit before any
     * empty bottle is taken.
     */
    public record InventoryStats(List<Integer> emptyStacks, int freeSpace) {
        public int emptyBottles() {
            return emptyStacks.stream().mapToInt(Integer::intValue).sum();
        }

        /** The most bottles that fit, up to limit: a stack frees its slot only when all of it is taken. */
        public int convertible(int limit) {
            for (int bottles = Math.min(limit, emptyBottles()); bottles > 0; bottles--) {
                int remaining = bottles;
                int space = freeSpace;
                for (int stack : emptyStacks) {
                    if (stack > remaining) break;
                    remaining -= stack;
                    space += 64;
                }
                if (space >= bottles) return bottles;
            }
            return 0;
        }
    }

    public InventoryStats scanInventory(PlayerInventory inv) {
        // Same comparison as removeItem and addItem: a renamed bottle is neither taken nor stacked with.
        ItemStack emptyBottle = new ItemStack(Material.GLASS_BOTTLE);
        ItemStack xpBottle = new ItemStack(Material.EXPERIENCE_BOTTLE);
        List<Integer> emptyStacks = new ArrayList<>();
        int space = 0;

        for (ItemStack item : inv.getStorageContents()) {
            if (item == null) {
                space += 64;
            } else if (item.isSimilar(emptyBottle)) {
                emptyStacks.add(item.getAmount());
            } else if (item.isSimilar(xpBottle)) {
                space += 64 - item.getAmount();
            }
        }
        return new InventoryStats(emptyStacks, space);
    }

    public int getCurrentExp(Player player) {
        return player.calculateTotalExperiencePoints();
    }

    public int getMaxBottlesToConvert(Player player) {
        return scanInventory(player.getInventory()).convertible(getCurrentExp(player) / EXP_PER_BOTTLE);
    }

    public void convertSpecific(Player player, int bottleAmount) {
        if (bottleAmount <= 0) {
            plugin.sendMessage(player, "invalid-amount");
            return;
        }
        int requiredExp = bottleAmount * EXP_PER_BOTTLE;
        int playerExp = getCurrentExp(player);

        if (playerExp < requiredExp) {
            plugin.sendMessage(player, "not-enough-exp", "required", String.valueOf(requiredExp), "current",
                    String.valueOf(playerExp), "level_required", String.valueOf(XpLevels.levelRequiredFor(requiredExp)),
                    "level", String.valueOf(XpLevels.levelForPoints(playerExp)));
            return;
        }

        InventoryStats stats = scanInventory(player.getInventory());

        if (stats.emptyBottles() < bottleAmount) {
            plugin.sendMessage(player, "not-enough-empty", "needed", String.valueOf(bottleAmount), "current",
                    String.valueOf(stats.emptyBottles()));
            return;
        }

        int available = stats.convertible(bottleAmount);
        if (available < bottleAmount) {
            plugin.sendMessage(player, "not-enough-space", "available", String.valueOf(available));
            return;
        }

        performConversion(player, bottleAmount);
        plugin.sendMessage(player, "success-specific", "amount", String.valueOf(bottleAmount));
    }

    public void convertMax(Player player) {
        int playerExp = getCurrentExp(player);

        InventoryStats stats = scanInventory(player.getInventory());
        int maxByExp = playerExp / EXP_PER_BOTTLE;
        int maxBottles = Math.min(maxByExp, stats.emptyBottles());

        if (maxBottles <= 0) {
            if (stats.emptyBottles() == 0) {
                plugin.sendMessage(player, "no-empty-bottles");
            } else {
                plugin.sendMessage(player, "not-enough-exp-for-one");
            }
            return;
        }

        int actualBottles = stats.convertible(maxBottles);
        if (actualBottles <= 0) {
            plugin.sendMessage(player, "not-enough-space-even");
            return;
        }

        performConversion(player, actualBottles);
        plugin.sendMessage(player, "success-max", "actual", String.valueOf(actualBottles));
    }

    private void performConversion(Player player, int bottleAmount) {
        PlayerInventory inventory = player.getInventory();
        int requiredExp = bottleAmount * EXP_PER_BOTTLE;

        inventory.removeItem(new ItemStack(Material.GLASS_BOTTLE, bottleAmount));
        player.giveExp(-requiredExp);
        Map<Integer, ItemStack> leftoverItems = inventory.addItem(
                new ItemStack(Material.EXPERIENCE_BOTTLE, bottleAmount));

        if (!leftoverItems.isEmpty()) {
            Location dropLocation = player.getLocation();
            World world = player.getWorld();
            for (ItemStack item : leftoverItems.values()) {
                world.dropItemNaturally(dropLocation, item);
            }
        }
    }
}
