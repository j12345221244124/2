package com.donututils.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Every item with its display name, plus a forgiving name search ("gold block" finds "Block of Gold"). */
public final class ItemCatalog {
	private static final Set<String> STOP = Set.of("of", "a", "an", "the", "and", "with", "for", "in");

	private static List<Item> all;
	private static Map<Item, String> names;
	private static Map<Identifier, Item> byId;

	private ItemCatalog() {}

	private static void ensure() {
		if (all != null) return;
		all = new ArrayList<>();
		names = new HashMap<>();
		byId = new HashMap<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.AIR) continue;
			all.add(item);
			names.put(item, item.getDefaultInstance().getHoverName().getString());
			byId.put(BuiltInRegistries.ITEM.getKey(item), item);
		}
	}

	public static List<Item> all() {
		ensure();
		return all;
	}

	public static String name(Item item) {
		ensure();
		String n = names.get(item);
		return n == null ? BuiltInRegistries.ITEM.getKey(item).getPath() : n;
	}

	/** Null if there is no such item. */
	public static Item byId(Identifier id) {
		ensure();
		return byId.get(id);
	}

	/** False for items nobody can sell or order (command blocks, spawn eggs, barriers...). Keeps "search everything" shorter. */
	public static boolean isOrderable(Item item) {
		String p = BuiltInRegistries.ITEM.getKey(item).getPath();
		if (p.endsWith("_spawn_egg") || p.startsWith("test_") || p.startsWith("structure_")) return false;
		return switch (p) {
			case "light", "barrier", "bedrock", "debug_stick", "jigsaw", "knowledge_book", "spawner",
					"trial_spawner", "end_portal_frame", "reinforced_deepslate", "petrified_oak_slab",
					"command_block", "chain_command_block", "repeating_command_block", "command_block_minecart",
					"farmland", "budding_amethyst" -> false;
			default -> true;
		};
	}

	/** Lower-case words of the text, without filler words like "of" and "the". */
	public static List<String> tokens(String text) {
		List<String> out = new ArrayList<>();
		for (String t : text.toLowerCase().split("[^a-z0-9]+")) {
			if (t.isEmpty() || STOP.contains(t)) continue;
			out.add(t);
		}
		return out;
	}

	private static String singular(String t) {
		if (t.length() > 4 && t.endsWith("ies")) return t.substring(0, t.length() - 3) + "y";
		if (t.length() > 3 && t.endsWith("s") && !t.endsWith("ss")) return t.substring(0, t.length() - 1);
		return t;
	}

	/**
	 * True if every word of the query appears in the item's name or id, in any order.
	 * "gold block", "block of gold" and "gold blocks" all find "Block of Gold".
	 */
	public static boolean matches(String query, String name, String idPath) {
		String q = query.trim().toLowerCase();
		if (q.isEmpty()) return true;
		String hay = (name + " " + idPath.replace('_', ' ')).toLowerCase();
		List<String> toks = tokens(q);
		if (toks.isEmpty()) return hay.contains(q);
		for (String t : toks) {
			if (!hay.contains(t) && !hay.contains(singular(t))) return false;
		}
		return true;
	}

	/** True if the query has exactly the same words as the name (ignoring order and plurals). */
	public static boolean exact(String query, String name) {
		Set<String> a = new HashSet<>();
		for (String t : tokens(query)) a.add(singular(t));
		Set<String> b = new HashSet<>();
		for (String t : tokens(name)) b.add(singular(t));
		return !a.isEmpty() && a.equals(b);
	}
}
