package me.unknownskittle.saturnic.impl.feature.highway.kit;

import java.util.HashMap;
import java.util.Map;

public final class KitItem {
    public String itemId; // minecraft:obsidian
    public int count;
    public Map<String, Integer> enchantments = new HashMap<>(); // optional
    public int preferredSlot = -1; // inventory slot index, -1 = any

    public KitItem() {}
    public KitItem(String itemId, int count, Map<String, Integer> enchantments, int preferredSlot) {
        this.itemId = itemId;
        this.count = count;
        this.enchantments = enchantments == null ? new HashMap<>() : new HashMap<>(enchantments);
        this.preferredSlot = preferredSlot;
    }
}
