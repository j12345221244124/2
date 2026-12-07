package com.donututils.util;

import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

/**
 * Groups items for the scan and the price viewer.
 * BLOCKS = every placeable building block (blocks, slabs, stairs, walls, fences, smooth/polished/cut variants...).
 * MISC   = everything else (totems, shells, tools, food, potions, ...).
 * FARM   = crops, seeds, saplings and common animal / mob farm drops.
 * Farmable items are never counted as BLOCKS (so pumpkins, melons, hay and bamboo are FARM, not BLOCKS).
 */
public enum ItemCategory {
	ALL("All items"),
	MISC("No blocks (misc items)"),
	BLOCKS("Blocks, slabs, stairs only"),
	FARM("Farmable only");

	public final String label;

	ItemCategory(String label) {
		this.label = label;
	}

	public static String[] labels() {
		ItemCategory[] v = values();
		String[] out = new String[v.length];
		for (int i = 0; i < v.length; i++) out[i] = v[i].label;
		return out;
	}

	public static ItemCategory of(int index) {
		ItemCategory[] v = values();
		return v[Math.floorMod(index, v.length)];
	}

	public boolean accepts(Item item) {
		return switch (this) {
			case ALL -> true;
			case MISC -> !isBlockLike(item);
			case BLOCKS -> isBlockLike(item);
			case FARM -> isFarmable(item);
		};
	}

	private static final Set<String> FARM_IDS = Set.of(
			"wheat", "wheat_seeds", "carrot", "potato", "poisonous_potato", "beetroot", "beetroot_seeds",
			"melon", "melon_slice", "melon_seeds", "pumpkin", "pumpkin_seeds", "sugar_cane", "bamboo", "cactus",
			"kelp", "dried_kelp_block", "dried_kelp", "sea_pickle", "nether_wart", "cocoa_beans", "sweet_berries",
			"glow_berries", "brown_mushroom", "red_mushroom", "chorus_fruit", "chorus_flower", "torchflower_seeds",
			"pitcher_pod", "hay_block", "apple", "bone_meal", "egg", "feather", "leather", "rabbit_hide",
			"rabbit_foot", "beef", "porkchop", "chicken", "mutton", "rabbit", "cooked_beef", "cooked_porkchop",
			"cooked_chicken", "cooked_mutton", "cooked_rabbit", "honeycomb", "honey_bottle", "string",
			"gunpowder", "bone", "spider_eye", "rotten_flesh", "slime_ball", "ender_pearl", "ink_sac",
			"glow_ink_sac", "scute", "turtle_egg", "sniffer_egg", "mangrove_propagule", "cherry_sapling");

	public static boolean isFarmable(Item item) {
		String p = BuiltInRegistries.ITEM.getKey(item).getPath();
		return p.endsWith("_sapling") || FARM_IDS.contains(p);
	}

	/** Placeable blocks and their variants, except farmables and a few functional items that count as misc. */
	public static boolean isBlockLike(Item item) {
		if (!(item instanceof BlockItem)) return false;
		if (isFarmable(item)) return false;
		String p = BuiltInRegistries.ITEM.getKey(item).getPath();
		if (p.endsWith("_sign") || p.endsWith("_banner") || p.endsWith("_bed") || p.endsWith("_head")
				|| p.endsWith("_skull") || p.endsWith("torch") || p.endsWith("lantern") || p.endsWith("_seeds")
				|| p.equals("redstone") || p.equals("cake") || p.equals("repeater") || p.equals("comparator")
				|| p.equals("lever") || p.equals("flower_pot") || p.equals("lily_pad") || p.equals("vine")) {
			return false;
		}
		return true;
	}
}
