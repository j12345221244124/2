package com.donututils.module;

import com.donututils.Config;
import com.donututils.gui.ItemPickerScreen;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.NumSetting;
import com.donututils.setting.TextSetting;
import com.donututils.util.PriceParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/**
 * DonutSMP auto-sell: opens /orders, finds orders for the items you picked whose
 * per-item price is at or above your minimum, and fills them from your inventory.
 */
public class AutoSellModule extends Module {
	/** Selected items -> minimum price per item. */
	public final Map<Identifier, Double> items = new LinkedHashMap<>();

	public final NumSetting defaultPrice = new NumSetting("Default min price (each)", 100, 0);
	public final NumSetting clickDelay = new NumSetting("Click delay (ticks)", 4, 1);
	public final NumSetting cycleDelay = new NumSetting("Delay between cycles (ticks)", 60, 20);
	public final NumSetting maxPages = new NumSetting("Pages to scan", 3, 1);
	public final TextSetting command = new TextSetting("Orders command", "orders");
	public final TextSetting listTitle = new TextSetting("Orders menu title contains", "order");
	public final TextSetting confirmText = new TextSetting("Confirm button contains", "confirm");
	public final TextSetting nextText = new TextSetting("Next-page button contains", "next");
	public final BoolSetting debug = new BoolSetting("Debug: dump menus to chat", false);
	public final ActionSetting pick = new ActionSetting("Items to sell", "Select items...",
			parent -> Minecraft.getInstance().gui.setScreen(new ItemPickerScreen(parent, this)));

	private enum State { LIST, FILL, CONFIRM, FINISH }

	private boolean active;
	private State state = State.LIST;
	private int cycleTicks, clickCooldown, idleCooldown, pagesSeen, depositClicks, listSync = -1, lastDumpSync = -1;
	private Item fillItem;

	public AutoSellModule() {
		super("AutoSell (DonutSMP)", "Fills /orders for selected items when the price per item is high enough.");
		settings.add(pick);
		settings.add(defaultPrice);
		settings.add(clickDelay);
		settings.add(cycleDelay);
		settings.add(maxPages);
		settings.add(command);
		settings.add(listTitle);
		settings.add(confirmText);
		settings.add(nextText);
		settings.add(debug);
	}

	@Override
	public void onDisable() {
		abort(Minecraft.getInstance());
	}

	@Override
	public void onTick(Minecraft mc) {
		if (mc.player == null || mc.gameMode == null) return;
		if (clickCooldown > 0) clickCooldown--;
		if (idleCooldown > 0) idleCooldown--;

		Screen screen = mc.gui.screen();
		AbstractContainerMenu menu = mc.player.containerMenu;
		boolean container = screen instanceof AbstractContainerScreen<?> && menu instanceof ChestMenu;

		if (active && ++cycleTicks > 200) {
			abort(mc);
			return;
		}

		if (!container) {
			if (!active && screen == null && idleCooldown <= 0 && hasSellable(mc)) startCycle(mc);
			if (active && screen == null && state == State.FINISH && clickCooldown <= 0) endCycle(mc, 20);
			return;
		}
		if (!active) return;

		ChestMenu gm = (ChestMenu) menu;
		String title = screen.getTitle().getString();
		if (debug.get() && gm.containerId != lastDumpSync) {
			lastDumpSync = gm.containerId;
			dump(mc, gm, title);
		}
		int size = gm.getRowCount() * 9;
		int delay = Math.max(1, clickDelay.asInt());

		switch (state) {
			case LIST -> {
				if (clickCooldown > 0) return;
				if (!title.toLowerCase().contains(listTitle.get().toLowerCase())) return;
				listSync = gm.containerId;
				for (int i = 0; i < size; i++) {
					ItemStack st = gm.slots.get(i).getItem();
					if (st.isEmpty()) continue;
					Double min = items.get(BuiltInRegistries.ITEM.getKey(st.getItem()));
					if (min == null || countInInventory(mc, st.getItem()) == 0) continue;
					OptionalDouble price = PriceParser.findPrice(textLines(st));
					if (price.isEmpty() || price.getAsDouble() < min) continue;
					click(mc, gm.containerId, i, ContainerInput.PICKUP);
					fillItem = st.getItem();
					depositClicks = 0;
					state = State.FILL;
					clickCooldown = delay;
					return;
				}
				// Nothing matching on this page: try the next one, otherwise finish.
				if (pagesSeen < maxPages.asInt() - 1) {
					int next = findButton(gm, size, nextText.get());
					if (next >= 0) {
						click(mc, gm.containerId, next, ContainerInput.PICKUP);
						pagesSeen++;
						clickCooldown = delay * 2;
						return;
					}
				}
				endCycle(mc, Math.max(20, cycleDelay.asInt()));
			}
			case FILL -> {
				if (gm.containerId == listSync || clickCooldown > 0) return; // still waiting for the fill menu
				if (depositClicks < 60) {
					for (Slot slot : gm.slots) {
						if (slot.container instanceof Inventory && slot.hasItem() && slot.getItem().is(fillItem)) {
							click(mc, gm.containerId, slot.index, ContainerInput.QUICK_MOVE);
							depositClicks++;
							clickCooldown = delay;
							return;
						}
					}
				}
				state = State.CONFIRM;
				clickCooldown = delay;
			}
			case CONFIRM -> {
				if (clickCooldown > 0) return;
				int btn = findButton(gm, size, confirmText.get());
				if (btn >= 0) click(mc, gm.containerId, btn, ContainerInput.PICKUP);
				state = State.FINISH;
				clickCooldown = delay * 3;
			}
			case FINISH -> {
				if (clickCooldown > 0) return;
				endCycle(mc, 20);
			}
		}
	}

	private void startCycle(Minecraft mc) {
		String cmd = command.get().trim().replaceFirst("^/", "");
		if (cmd.isEmpty()) return;
		mc.player.connection.sendCommand(cmd);
		active = true;
		state = State.LIST;
		cycleTicks = 0;
		pagesSeen = 0;
		clickCooldown = 10;
	}

	private void endCycle(Minecraft mc, int idle) {
		if (mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
		active = false;
		state = State.LIST;
		idleCooldown = idle;
	}

	private void abort(Minecraft mc) {
		if (mc != null && mc.player != null && active && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
			mc.player.closeContainer();
		}
		active = false;
		state = State.LIST;
		idleCooldown = Math.max(20, cycleDelay.asInt());
	}

	private void click(Minecraft mc, int containerId, int slot, ContainerInput type) {
		mc.gameMode.handleContainerInput(containerId, slot, 0, type, mc.player);
	}

	private int findButton(ChestMenu gm, int size, String text) {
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

	private boolean hasSellable(Minecraft mc) {
		if (items.isEmpty()) return false;
		Inventory inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getItem(i);
			if (!st.isEmpty() && items.containsKey(BuiltInRegistries.ITEM.getKey(st.getItem()))) return true;
		}
		return false;
	}

	private int countInInventory(Minecraft mc, Item item) {
		Inventory inv = mc.player.getInventory();
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getItem(i);
			if (st.is(item)) n += st.getCount();
		}
		return n;
	}

	/** Lore lines first, then the display name. */
	private static List<String> textLines(ItemStack st) {
		List<String> out = new ArrayList<>();
		ItemLore lore = st.get(DataComponents.LORE);
		if (lore != null) {
			for (Component c : lore.lines()) out.add(c.getString());
		}
		out.add(st.getHoverName().getString());
		return out;
	}

	private void dump(Minecraft mc, ChestMenu gm, String title) {
		say(mc, "\u00a7e[AutoSell] Menu \"" + title + "\" (id " + gm.containerId + ")");
		int size = gm.getRowCount() * 9;
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			String line = "[" + i + "] " + BuiltInRegistries.ITEM.getKey(st.getItem()).getPath() + " | "
					+ String.join(" | ", textLines(st));
			say(mc, "\u00a77" + line);
		}
	}

	private static void say(Minecraft mc, String msg) {
		if (mc.player != null) mc.player.sendSystemMessage(Component.literal(msg));
		System.out.println(msg.replaceAll("\u00a7.", ""));
	}

	@Override
	protected void writeExtra(JsonObject o) {
		JsonObject obj = new JsonObject();
		items.forEach((id, price) -> obj.addProperty(id.toString(), price));
		o.add("items", obj);
	}

	@Override
	protected void readExtra(JsonObject o) {
		items.clear();
		if (!o.has("items") || !o.get("items").isJsonObject()) return;
		for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("items").entrySet()) {
			Identifier id = Identifier.tryParse(e.getKey());
			if (id != null && BuiltInRegistries.ITEM.containsKey(id)) items.put(id, e.getValue().getAsDouble());
		}
	}

	public void saveItems() {
		Config.save();
	}
}
