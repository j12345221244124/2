package com.donututils.module;

import com.donututils.Config;
import com.donututils.gui.ItemPickerScreen;
import com.donututils.gui.OrderBrowserScreen;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.NumSetting;
import com.donututils.setting.TextSetting;
import com.donututils.util.OrdersUtil;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/**
 * Order Prices: opens /orders, reads every page and remembers the price of each order
 * (it never fills anything). Browse the result with the price viewer.
 */
public class OrderScannerModule extends Module implements ItemSelection {
	/** Items to check -> highlight price (orders at or above it are highlighted in the viewer). */
	public final Map<Identifier, Double> items = new LinkedHashMap<>();

	/** Result of the latest finished scan. A new list object is created for each scan. */
	public List<OrderEntry> results = new ArrayList<>();
	public boolean scanning;
	public long lastScan;

	public final ActionSetting view = new ActionSetting("Price viewer", "Open viewer...",
			parent -> Minecraft.getInstance().gui.setScreen(new OrderBrowserScreen(parent, this)));
	public final ActionSetting scanNow = new ActionSetting("Scan", "Scan now", parent -> requestScan());
	public final ActionSetting pick = new ActionSetting("Items to check", "Select items...",
			parent -> Minecraft.getInstance().gui.setScreen(new ItemPickerScreen(parent, this)));
	public final BoolSetting scanAll = new BoolSetting("Scan every item (ignore list)", false);
	public final NumSetting interval = new NumSetting("Auto-scan every (seconds, 0 = off)", 90, 0);
	public final NumSetting maxPages = new NumSetting("Pages to scan", 5, 1);
	public final NumSetting clickDelay = new NumSetting("Click delay (ticks)", 4, 1);
	public final TextSetting command = new TextSetting("Orders command", "orders");
	public final TextSetting listTitle = new TextSetting("Orders menu title contains", "order");
	public final TextSetting nextText = new TextSetting("Next-page button contains", "next");
	public final BoolSetting debug = new BoolSetting("Debug: dump menus to chat", false);

	private boolean requested;
	private long nextScanAt;
	private int cycleTicks, clickCooldown, idleCooldown, pagesRead, waitTicks, lastDumpSync = -1;
	private String lastSig;
	private List<OrderEntry> building = new ArrayList<>();

	public OrderScannerModule() {
		super("Order Prices", "Scans /orders and lists the price of every order. Sort by most expensive and more.");
		settings.add(view);
		settings.add(scanNow);
		settings.add(pick);
		settings.add(scanAll);
		settings.add(interval);
		settings.add(maxPages);
		settings.add(clickDelay);
		settings.add(command);
		settings.add(listTitle);
		settings.add(nextText);
		settings.add(debug);
	}

	// ---- ItemSelection (used by the item picker) ----

	@Override
	public Map<Identifier, Double> selectedItems() {
		return items;
	}

	@Override
	public double defaultPriceValue() {
		return 1000;
	}

	@Override
	public void saveSelection() {
		Config.save();
	}

	@Override
	public String priceLabel() {
		return "Highlight at (each)";
	}

	@Override
	public String selectionTitle() {
		return "Items to check";
	}

	@Override
	public String status() {
		if (scanning) return "Scanning /orders... page " + Math.max(1, pagesRead);
		if (lastScan > 0) {
			return "Last scan " + OrdersUtil.ago(System.currentTimeMillis() - lastScan) + ": "
					+ results.size() + " orders";
		}
		return "No scan yet";
	}

	/** Starts a scan as soon as possible. Turns the module on if it is off. */
	public void requestScan() {
		requested = true;
		if (!isEnabled()) setEnabled(true);
	}

	// ---- Logic ----

	@Override
	public void onEnable() {
		nextScanAt = System.currentTimeMillis() + 2000;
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

		if (!scanning) {
			boolean due = interval.get() > 0 && System.currentTimeMillis() >= nextScanAt;
			if (screen == null && idleCooldown <= 0 && (requested || due)) start(mc);
			return;
		}

		if (++cycleTicks > 600) {
			abort(mc);
			return;
		}
		if (!container) {
			// The menu never opened (wrong command, server lag...).
			if (screen == null && cycleTicks > 80) abort(mc);
			return;
		}
		if (clickCooldown > 0) return;

		ChestMenu gm = (ChestMenu) menu;
		String title = screen.getTitle().getString();
		if (!title.toLowerCase().contains(listTitle.get().toLowerCase())) return;
		if (debug.get() && gm.containerId != lastDumpSync) {
			lastDumpSync = gm.containerId;
			OrdersUtil.dump(mc, gm, title);
		}

		int size = gm.getRowCount() * 9;
		int delay = Math.max(1, clickDelay.asInt());

		// Fingerprint of the page, so we notice when the next page has actually loaded.
		StringBuilder sig = new StringBuilder();
		int nonEmpty = 0;
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			nonEmpty++;
			sig.append(i).append(':').append(BuiltInRegistries.ITEM.getKey(st.getItem())).append(':')
					.append(OrdersUtil.textLines(st).hashCode()).append(';');
		}
		if (nonEmpty == 0 || sig.toString().equals(lastSig)) {
			// Items haven't arrived yet, or the page didn't change after clicking next.
			if (++waitTicks > 40) finish(mc);
			return;
		}
		lastSig = sig.toString();
		waitTicks = 0;
		pagesRead++;

		boolean all = scanAll.get() || items.isEmpty();
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			Identifier id = BuiltInRegistries.ITEM.getKey(st.getItem());
			if (!all && !items.containsKey(id)) continue;
			OptionalDouble price = PriceParser.findPrice(OrdersUtil.textLines(st));
			if (price.isEmpty()) continue;
			building.add(new OrderEntry(st.getItem(), st.getHoverName().getString(), price.getAsDouble(), pagesRead, i));
		}

		if (pagesRead < maxPages.asInt()) {
			int next = OrdersUtil.findButton(gm, size, nextText.get());
			if (next >= 0) {
				mc.gameMode.handleContainerInput(gm.containerId, next, 0, ContainerInput.PICKUP, mc.player);
				clickCooldown = delay * 3;
				return;
			}
		}
		finish(mc);
	}

	private void start(Minecraft mc) {
		String cmd = command.get().trim().replaceFirst("^/", "");
		if (cmd.isEmpty()) return;
		if (!ModuleManager.acquire(this)) return; // another module is using /orders
		mc.player.connection.sendCommand(cmd);
		scanning = true;
		requested = false;
		cycleTicks = 0;
		pagesRead = 0;
		waitTicks = 0;
		lastSig = null;
		building = new ArrayList<>();
		clickCooldown = 10;
	}

	private void finish(Minecraft mc) {
		results = building;
		building = new ArrayList<>();
		lastScan = System.currentTimeMillis();
		close(mc);
		scheduleNext(1);
	}

	private void abort(Minecraft mc) {
		close(mc);
		building = new ArrayList<>();
		scheduleNext(1);
	}

	private void close(Minecraft mc) {
		if (mc != null && mc.player != null && scanning && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
			mc.player.closeContainer();
		}
		scanning = false;
		requested = false;
		idleCooldown = 20;
		ModuleManager.release(this);
	}

	private void scheduleNext(int factor) {
		long secs = Math.max(10, interval.asInt()) * factor;
		nextScanAt = System.currentTimeMillis() + secs * 1000L;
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
}
