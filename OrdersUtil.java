package com.donututils.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** Helpers shared by the modules that read the /orders menu. */
public final class OrdersUtil {
	private OrdersUtil() {}

	/** Lore lines first, then the display name. */
	public static List<String> textLines(ItemStack st) {
		List<String> out = new ArrayList<>();
		ItemLore lore = st.get(DataComponents.LORE);
		if (lore != null) {
			for (Component c : lore.lines()) out.add(c.getString());
		}
		out.add(st.getHoverName().getString());
		return out;
	}

	/** First slot whose lore or name contains the text, or -1. */
	public static int findButton(ChestMenu gm, int size, String text) {
		String needle = text.trim().toLowerCase();
		if (needle.isEmpty()) return -1;
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			for (String line : textLines(st)) {
				if (line.toLowerCase().contains(needle)) return i;
			}
		}
		return -1;
	}

	public static void say(Minecraft mc, String msg) {
		if (mc.player != null) mc.player.sendSystemMessage(Component.literal(msg));
		System.out.println(msg.replaceAll("§.", ""));
	}

	/** Prints every slot of the menu to chat and the log, for tuning the text settings. */
	public static void dump(Minecraft mc, ChestMenu gm, String title) {
		say(mc, "§e[DonutUtils] Menu \"" + title + "\" (id " + gm.containerId + ")");
		int size = gm.getRowCount() * 9;
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			String line = "[" + i + "] " + BuiltInRegistries.ITEM.getKey(st.getItem()).getPath() + " | "
					+ String.join(" | ", textLines(st));
			say(mc, "§7" + line);
		}
	}

	/** 1250000 -> "1,250,000" */
	public static String money(double v) {
		if (v == Math.floor(v) && Math.abs(v) < 1e15) return String.format(Locale.US, "%,d", (long) v);
		return String.format(Locale.US, "%,.2f", v);
	}

	/** 1250000 -> "1.25M" */
	public static String compact(double v) {
		if (v >= 1_000_000_000d) return trimZeros(v / 1_000_000_000d) + "B";
		if (v >= 1_000_000d) return trimZeros(v / 1_000_000d) + "M";
		if (v >= 1_000d) return trimZeros(v / 1_000d) + "K";
		return trimZeros(v);
	}

	private static String trimZeros(double v) {
		String s = String.format(Locale.US, "%.2f", v);
		if (s.contains(".")) {
			s = s.replaceAll("0+$", "");
			if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
		}
		return s;
	}

	public static String ago(long millis) {
		long s = Math.max(0, millis / 1000);
		if (s < 60) return s + "s ago";
		if (s < 3600) return (s / 60) + "m ago";
		return (s / 3600) + "h ago";
	}
}
