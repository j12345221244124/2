package com.donututils.module;

import com.donututils.Config;
import com.donututils.gui.ItemPickerScreen;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.NumSetting;
import com.donututils.setting.TextSetting;
import com.donututils.util.PriceParser;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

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
			parent -> MinecraftClient.getInstance().setScreen(new ItemPickerScreen(parent, this)));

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
		MinecraftClient mc = MinecraftClient.getInstance();
		abort(mc);
	}

	@Override
	public void onTick(MinecraftClient mc) {
		if (mc.player == null || mc.interactionManager == null) return;
		if (clickCooldown > 0) clickCooldown--;
		if (idleCooldown > 0) idleCooldown--;

		Screen screen = mc.currentScreen;
		ScreenHandler handler = mc.player.currentScreenHandler;
		boolean container = screen instanceof HandledScreen<?> && handler instanceof GenericContainerScreenHandler;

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

		GenericContainerScreenHandler gh = (GenericContainerScreenHandler) handler;
		String title = screen.getTitle().getString();
		if (debug.get() && gh.syncId != lastDumpSync) {
			lastDumpSync = gh.syncId;
			dump(mc, gh, title);
		}
		int size = gh.getRows() * 9;
		int delay = Math.max(1, clickDelay.asInt());

		switch (state) {
			case LIST -> {
				if (clickCooldown > 0) return;
				if (!title.toLowerCase().contains(listTitle.get().toLowerCase())) return;
				listSync = gh.syncId;
				for (int i = 0; i < size; i++) {
					ItemStack st = gh.slots.get(i).getStack();
					if (st.isEmpty()) continue;
					Double min = items.get(Registries.ITEM.getId(st.getItem()));
					if (min == null || countInInventory(mc, st.getItem()) == 0) continue;
					OptionalDouble price = PriceParser.findPrice(textLines(st));
					if (price.isEmpty() || price.getAsDouble() < min) continue;
					click(mc, gh.syncId, i, SlotActionType.PICKUP);
					fillItem = st.getItem();
					depositClicks = 0;
					state = State.FILL;
					clickCooldown = delay;
					return;
				}
				// Nothing matching on this page: try the next one, otherwise finish.
				if (pagesSeen < maxPages.asInt() - 1) {
					int next = findButton(gh, size, nextText.get());
					if (next >= 0) {
						click(mc, gh.syncId, next, SlotActionType.PICKUP);
						pagesSeen++;
						clickCooldown = delay * 2;
						return;
					}
				}
				endCycle(mc, Math.max(20, cycleDelay.asInt()));
			}
			case FILL -> {
				if (gh.syncId == listSync || clickCooldown > 0) return; // still waiting for the fill menu
				if (depositClicks < 60) {
					for (Slot slot : gh.slots) {
						if (slot.inventory instanceof PlayerInventory && slot.hasStack()
								&& slot.getStack().isOf(fillItem)) {
							click(mc, gh.syncId, slot.id, SlotActionType.QUICK_MOVE);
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
				int btn = findButton(gh, size, confirmText.get());
				if (btn >= 0) click(mc, gh.syncId, btn, SlotActionType.PICKUP);
				state = State.FINISH;
				clickCooldown = delay * 3;
			}
			case FINISH -> {
				if (clickCooldown > 0) return;
				endCycle(mc, 20);
			}
		}
	}

	private void startCycle(MinecraftClient mc) {
		String cmd = command.get().trim().replaceFirst("^/", "");
		if (cmd.isEmpty()) return;
		mc.player.networkHandler.sendChatCommand(cmd);
		active = true;
		state = State.LIST;
		cycleTicks = 0;
		pagesSeen = 0;
		clickCooldown = 10;
	}

	private void endCycle(MinecraftClient mc, int idle) {
		if (mc.player != null && mc.currentScreen instanceof HandledScreen<?>) mc.player.closeHandledScreen();
		active = false;
		state = State.LIST;
		idleCooldown = idle;
	}

	private void abort(MinecraftClient mc) {
		if (mc != null && mc.player != null && active && mc.currentScreen instanceof HandledScreen<?>) {
			mc.player.closeHandledScreen();
		}
		active = false;
		state = State.LIST;
		idleCooldown = Math.max(20, cycleDelay.asInt());
	}

	private void click(MinecraftClient mc, int syncId, int slot, SlotActionType type) {
		mc.interactionManager.clickSlot(syncId, slot, 0, type, mc.player);
	}

	private int findButton(GenericContainerScreenHandler gh, int size, String text) {
		String needle = text.trim().toLowerCase();
		if (needle.isEmpty()) return -1;
		for (int i = 0; i < size; i++) {
			ItemStack st = gh.slots.get(i).getStack();
			if (st.isEmpty()) continue;
			for (String line : textLines(st)) {
				if (line.toLowerCase().contains(needle)) return i;
			}
		}
		return -1;
	}

	private boolean hasSellable(MinecraftClient mc) {
		if (items.isEmpty()) return false;
		PlayerInventory inv = mc.player.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getStack(i);
			if (!st.isEmpty() && items.containsKey(Registries.ITEM.getId(st.getItem()))) return true;
		}
		return false;
	}

	private int countInInventory(MinecraftClient mc, Item item) {
		PlayerInventory inv = mc.player.getInventory();
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack st = inv.getStack(i);
			if (st.isOf(item)) n += st.getCount();
		}
		return n;
	}

	/** Lore lines first, then the display name. */
	private static List<String> textLines(ItemStack st) {
		List<String> out = new ArrayList<>();
		LoreComponent lore = st.get(DataComponentTypes.LORE);
		if (lore != null) {
			for (Text t : lore.lines()) out.add(t.getString());
		}
		out.add(st.getName().getString());
		return out;
	}

	private void dump(MinecraftClient mc, GenericContainerScreenHandler gh, String title) {
		say(mc, "§e[AutoSell] Menu \"" + title + "\" (syncId " + gh.syncId + ")");
		int size = gh.getRows() * 9;
		for (int i = 0; i < size; i++) {
			ItemStack st = gh.slots.get(i).getStack();
			if (st.isEmpty()) continue;
			String line = "[" + i + "] " + Registries.ITEM.getId(st.getItem()).getPath() + " | "
					+ String.join(" | ", textLines(st));
			say(mc, "§7" + line);
		}
	}

	private static void say(MinecraftClient mc, String msg) {
		if (mc.player != null) mc.player.sendMessage(Text.literal(msg), false);
		System.out.println(msg.replaceAll("§.", ""));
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
		for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("items").entrySet()) {
			Identifier id = Identifier.tryParse(e.getKey());
			if (id != null && Registries.ITEM.containsId(id)) items.put(id, e.getValue().getAsDouble());
		}
	}

	public void saveItems() {
		Config.save();
	}
}
