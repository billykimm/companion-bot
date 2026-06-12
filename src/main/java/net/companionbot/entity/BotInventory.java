package net.companionbot.entity;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;

import java.util.Arrays;

/**
 * Bot inventory — 36 slots like a player inventory.
 * Manages tools, weapons, food, and mined resources.
 */
public class BotInventory {
    private final BotEntity bot;
    private final ItemStack[] slots = new ItemStack[41]; // 36 inv + 4 armor + 1 offhand

    public BotInventory(BotEntity bot) {
        this.bot = bot;
        Arrays.fill(slots, ItemStack.EMPTY);
    }

    // ==================== ADD / REMOVE ====================

    /**
     * Add an item to the first available slot.
     * Returns leftover that couldn't be added.
     */
    public ItemStack addItem(ItemStack stack) {
        // First, try to merge into existing stacks
        for (int i = 0; i < 36; i++) {
            if (slots[i].isOf(stack.getItem()) && slots[i].getCount() < slots[i].getMaxCount()) {
                int space = slots[i].getMaxCount() - slots[i].getCount();
                int toAdd = Math.min(space, stack.getCount());
                slots[i].increment(toAdd);
                stack.decrement(toAdd);
                if (stack.isEmpty()) return ItemStack.EMPTY;
            }
        }
        // Then, try empty slots
        for (int i = 0; i < 36; i++) {
            if (slots[i].isEmpty()) {
                slots[i] = stack.copy();
                return ItemStack.EMPTY;
            }
        }
        return stack; // Full inventory, return leftover
    }

    /**
     * Count how many of a specific item the bot has.
     */
    public int countItem(Item item) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            if (slots[i].isOf(item)) {
                total += slots[i].getCount();
            }
        }
        return total;
    }

    /**
     * Remove up to 'count' of a specific item from inventory.
     * Returns how many were actually removed.
     */
    public int removeItem(Item item, int count) {
        int removed = 0;
        for (int i = 0; i < 36 && removed < count; i++) {
            if (slots[i].isOf(item)) {
                int toRemove = Math.min(slots[i].getCount(), count - removed);
                slots[i].decrement(toRemove);
                removed += toRemove;
                if (slots[i].isEmpty()) slots[i] = ItemStack.EMPTY;
            }
        }
        return removed;
    }

    // ==================== TOOLS ====================

    /**
     * Find the best tool for mining a block.
     * Returns the hotbar slot index, or -1 if no tool found.
     */
    public int findBestTool() {
        int bestSlot = -1;
        float bestSpeed = 1.0f;

        for (int i = 0; i < 9; i++) { // Hotbar only
            ItemStack stack = slots[i];
            if (stack.isEmpty()) continue;
            float speed = stack.getMiningSpeedMultiplier(bot.getWorld().getBlockState(
                bot.getBlockPos().down())); // Simplified — real impl checks target block
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /**
     * Find the best weapon in inventory for PvP.
     */
    public int findBestWeapon() {
        int bestSlot = -1;
        float bestDamage = 1.0f;

        for (int i = 0; i < 9; i++) {
            ItemStack stack = slots[i];
            if (stack.isEmpty()) continue;
            // Check if it's a weapon (sword > axe > other)
            float damage = 1.0f;
            if (stack.isOf(Items.NETHERITE_SWORD)) damage = 8.0f;
            else if (stack.isOf(Items.DIAMOND_SWORD)) damage = 7.0f;
            else if (stack.isOf(Items.IRON_SWORD)) damage = 6.0f;
            else if (stack.isOf(Items.STONE_SWORD)) damage = 5.0f;
            else if (stack.isOf(Items.WOODEN_SWORD)) damage = 4.0f;
            else if (stack.isOf(Items.NETHERITE_AXE)) damage = 10.0f;
            else if (stack.isOf(Items.DIAMOND_AXE)) damage = 9.0f;
            else if (stack.isOf(Items.IRON_AXE)) damage = 9.0f;
            else if (stack.isOf(Items.STONE_AXE)) damage = 9.0f;

            if (damage > bestDamage) {
                bestDamage = damage;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /**
     * Check if bot has food and return the slot.
     */
    public int findFood() {
        for (int i = 0; i < 36; i++) {
            if (!slots[i].isEmpty() && slots[i].getItem().getComponents().getFoodComponent() != null) {
                return i;
            }
        }
        return -1;
    }

    // ==================== EQUIP ====================

    /**
     * Equip the item at the given slot to the appropriate armor slot.
     */
    public void equipArmor(int slot) {
        ItemStack stack = slots[slot];
        EquipmentSlot armorSlot = getArmorSlot(stack);
        if (armorSlot != null) {
            ItemStack current = slots[36 + armorSlot.getEntitySlotId()];
            slots[36 + armorSlot.getEntitySlotId()] = stack;
            slots[slot] = current;
            syncEquipment();
        }
    }

    private EquipmentSlot getArmorSlot(ItemStack stack) {
        if (stack.isOf(Items.NETHERITE_HELMET) || stack.isOf(Items.DIAMOND_HELMET) ||
            stack.isOf(Items.IRON_HELMET) || stack.isOf(Items.CHAINMAIL_HELMET) ||
            stack.isOf(Items.LEATHER_HELMET)) return EquipmentSlot.HEAD;
        if (stack.isOf(Items.NETHERITE_CHESTPLATE) || stack.isOf(Items.DIAMOND_CHESTPLATE) ||
            stack.isOf(Items.IRON_CHESTPLATE) || stack.isOf(Items.CHAINMAIL_CHESTPLATE) ||
            stack.isOf(Items.LEATHER_CHESTPLATE)) return EquipmentSlot.CHEST;
        if (stack.isOf(Items.NETHERITE_LEGGINGS) || stack.isOf(Items.DIAMOND_LEGGINGS) ||
            stack.isOf(Items.IRON_LEGGINGS) || stack.isOf(Items.CHAINMAIL_LEGGINGS) ||
            stack.isOf(Items.LEATHER_LEGGINGS)) return EquipmentSlot.LEGS;
        if (stack.isOf(Items.NETHERITE_BOOTS) || stack.isOf(Items.DIAMOND_BOOTS) ||
            stack.isOf(Items.IRON_BOOTS) || stack.isOf(Items.CHAINMAIL_BOOTS) ||
            stack.isOf(Items.LEATHER_BOOTS)) return EquipmentSlot.FEET;
        return null;
    }

    /**
     * Sync inventory items to the entity equipment slots for rendering.
     */
    public void syncEquipment() {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            int idx = 36 + slot.getEntitySlotId();
            bot.equipStack(slot, idx < slots.length ? slots[idx] : ItemStack.EMPTY);
        }
    }

    /**
     * Get the ItemStack at a specific slot index.
     */
    public ItemStack getItem(int slot) {
        if (slot >= 0 && slot < slots.length) {
            return slots[slot];
        }
        return ItemStack.EMPTY;
    }

    /**
     * Set the ItemStack at a specific slot index.
     */
    public void setItem(int slot, ItemStack stack) {
        if (slot >= 0 && slot < slots.length) {
            slots[slot] = stack;
        }
    }

    // ==================== NBT ====================

    public void writeToNbt(NbtCompound nbt) {
        NbtList list = new NbtList();
        for (int i = 0; i < slots.length; i++) {
            if (!slots[i].isEmpty()) {
                NbtCompound tag = new NbtCompound();
                tag.putInt("Slot", i);
                slots[i].encodeAllowEmpty(tag);
                list.add(tag);
            }
        }
        nbt.put("BotInventory", list);
    }

    public void readFromNbt(NbtCompound nbt) {
        NbtList list = nbt.getList("BotInventory", 10);
        for (int i = 0; i < list.size(); i++) {
            NbtCompound tag = list.getCompound(i);
            int slot = tag.getInt("Slot");
            if (slot >= 0 && slot < slots.length) {
                slots[slot] = ItemStack.fromNbt(tag).orElse(ItemStack.EMPTY);
            }
        }
    }
}
