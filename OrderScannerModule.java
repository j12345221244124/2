package com.donututils.module;

import com.donututils.Config;
import com.donututils.gui.ItemPickerScreen;
import com.donututils.gui.OrderBrowserScreen;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.NumSetting;
import com.donututils.setting.TextSetting;
import com.donututils.util.ItemCatalog;
import com.donututils.util.OrdersUtil;
import com.donututils.util.PriceParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Order Prices. It never fills anything, it only reads prices.
 *
 * Per-item mode (default, when you picked items): for every picked item it runs the search command
 * (/order {item}), reads the first pages of results and keeps that item's highest orders.
 *
 * Full mode (no items picked, or "Scan everything" on): opens /orders and reads it page by page.
 */
public class OrderScannerModule extends Module implements ItemSelection {
	/** Items to check -> highlight price (rows at or above it are highlighted in the viewer). */
	public final Map<Identifier, Double> items = new LinkedHashMap<>();

	/** Result of the latest finished scan. A new list object is created for each scan. */
	public List<OrderEntry> results = new ArrayList<>();
	public boolean scanning;
	public long lastScan;

	public final ActionSetting view = new ActionSetting("Price viewer", "Open viewer...",
			parent -> Minecraft.getInstance().gui.setScreen(new OrderBrowserScreen(parent, this)));
	public final ActionSetting scanNow = new ActionSetting("Scan", "Scan now", parent -> requestScan(parent));
	public final ActionSetting pick = new ActionSetting("Items to check", "Select items...",
			parent -> Minecraft.getInstance().gui.setScreen(new ItemPickerScreen(parent, this)));
	public final TextSetting itemCommand = new TextSetting("Search command ({item} = item name)", "order {item}");
	public final NumSetting keepTop = new NumSetting("Highest orders kept per item", 5, 1);
	public final NumSetting itemPages = new NumSetting("Pages read per item", 2, 1);
	public final BoolSetting scanAll = new BoolSetting("Scan everything page by page", false);
	public final NumSetting interval = new NumSetting("Auto-scan every (seconds, 0 = off)", 120, 0);
	public final NumSetting maxPages = new NumSetting("Pages to scan (full mode)", 5, 1);
	public final NumSetting clickDelay = new NumSetting("Click delay (ticks)", 4, 1);
	public final TextSetting command = new TextSetting("Orders command (full mode)", "orders");
	public final TextSetting listTitle = new TextSetting("Orders menu title contains (full mode)", "order");
	public final TextSetting nextText = new TextSetting("Next-page button contains", "next");
	public final BoolSetting debug = new BoolSetting("Debug: dump menus to chat", false);

	private boolean requested;
	private boolean perItem;
	private boolean awaitingNext;
	/** Screen to go back to when a manually requested scan is done (the menu or the viewer). */
	private Screen returnScreen;
	/** Title of the last menu that did not look like the orders list (for diagnostics). */
	private String seenTitle;
	private long nextScanAt;
	private int cycleTicks, totalTicks, maxTotal, clickCooldown, idleCooldown, pagesRead, waitTicks;
	private int queueTotal, failMessages, lastDumpSync = -1;
	private String lastSig;
	private Item current;
	private final List<Item> queue = new ArrayList<>();
	private List<OrderEntry> building = new ArrayList<>();
	private List<OrderEntry> itemBuf = new ArrayList<>();

	public OrderScannerModule() {
		super("Order Prices", "Looks up the orders of the items you pick and shows their prices, with the average of the highest ones.");
		settings.add(view);
		settings.add(scanNow);
		settings.add(pick);
		settings.add(itemCommand);
		settings.add(keepTop);
		settings.add(itemPages);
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
		if (scanning) {
			if (perItem && current != null) {
				return "Scanning " + ItemCatalog.name(current) + " (" + (queueTotal - queue.size()) + "/" + queueTotal + ")";
			}
			return "Scanning /orders... page " + Math.max(1, pagesRead);
		}
		if (requested) return "Scan starting...";
		if (lastScan > 0) {
			return "Last scan " + OrdersUtil.ago(System.currentTimeMillis() - lastScan) + ": "
					+ results.size() + " orders";
		}
		return "No scan yet";
	}

	/**
	 * Starts a scan as soon as possible. Turns the module on if it is off.
	 * The scan runs even while a DonutUtils screen is open; afterwards that screen is shown again.
	 */
	public void requestScan(Screen from) {
		requested = true;
		returnScreen = from;
		if (!isEnabled()) setEnabled(true);
	}

	public void requestScan() {
		requestScan(null);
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
			// A requested scan may start from any screen except a chest menu; an automatic one needs no screen.
			boolean manualOk = requested && !(screen instanceof AbstractContainerScreen<?>);
			boolean autoOk = interval.get() > 0 && System.currentTimeMillis() >= nextScanAt && screen == null;
			if (idleCooldown <= 0 && (manualOk || autoOk)) start(mc);
			return;
		}

		if (++totalTicks > maxTotal) {
			abort(mc);
			return;
		}

		// Between two items: make sure the menu is closed, then search the next item.
		if (awaitingNext) {
			if (container) {
				mc.player.closeContainer();
				return;
			}
			if (clickCooldown > 0) return;
			startNext(mc);
			return;
		}

		if (++cycleTicks > (perItem ? 300 : 600)) {
			itemFailed(mc);
			return;
		}
		if (!container) {
			// The menu never opened (wrong command, server lag...).
			if (cycleTicks > 80) itemFailed(mc);
			return;
		}
		if (clickCooldown > 0) return;

		ChestMenu gm = (ChestMenu) menu;
		String title = screen.getTitle().getString();
		if (!perItem && !title.toLowerCase().contains(listTitle.get().toLowerCase())) {
			seenTitle = title;
			return;
		}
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
			if (++waitTicks > 40) donePages(mc);
			return;
		}
		lastSig = sig.toString();
		waitTicks = 0;
		pagesRead++;

		boolean all = scanAll.get() || items.isEmpty();
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty()) continue;
			if (perItem) {
				if (st.getItem() != current) continue;
			} else {
				Identifier id = BuiltInRegistries.ITEM.getKey(st.getItem());
				if (!all && !items.containsKey(id)) continue;
			}
			OptionalDouble price = PriceParser.findPrice(OrdersUtil.textLines(st));
			if (price.isEmpty()) continue;
			OrderEntry entry = new OrderEntry(st.getItem(), st.getHoverName().getString(), price.getAsDouble(), pagesRead, i);
			if (perItem) itemBuf.add(entry);
			else building.add(entry);
		}

		int pageLimit = perItem ? itemPages.asInt() : maxPages.asInt();
		if (pagesRead < pageLimit) {
			int next = OrdersUtil.findButton(gm, size, nextText.get());
			if (next >= 0) {
				mc.gameMode.handleContainerInput(gm.containerId, next, 0, ContainerInput.PICKUP, mc.player);
				clickCooldown = delay * 3;
				return;
			}
		}
		donePages(mc);
	}

	private void start(Minecraft mc) {
		if (!ModuleManager.acquire(this)) return; // another module is using /orders

		queue.clear();
		perItem = false;
		if (!scanAll.get() && !items.isEmpty()) {
			for (Identifier id : items.keySet()) {
				Item it = ItemCatalog.byId(id);
				if (it != null) queue.add(it);
			}
			perItem = !queue.isEmpty();
		}
		queueTotal = queue.size();

		scanning = true;
		requested = false;
		awaitingNext = false;
		failMessages = 0;
		totalTicks = 0;
		maxTotal = perItem ? queueTotal * 400 + 200 : 700;
		building = new ArrayList<>();
		itemBuf = new ArrayList<>();

		if (perItem) {
			startNext(mc);
			return;
		}
		String cmd = command.get().trim().replaceFirst("^/", "");
		if (cmd.isEmpty()) {
			abort(mc);
			return;
		}
		mc.player.connection.sendCommand(cmd);
		resetPage();
	}

	/** Runs the search for the next item in the queue. */
	private void startNext(Minecraft mc) {
		awaitingNext = false;
		if (queue.isEmpty()) {
			finish(mc);
			return;
		}
		current = queue.remove(0);
		String id = BuiltInRegistries.ITEM.getKey(current).getPath();
		String cmd = itemCommand.get()
				.replace("{item}", id.replace('_', ' '))
				.replace("{id}", id)
				.replace("{name}", ItemCatalog.name(current))
				.trim().replaceFirst("^/", "");
		if (cmd.isEmpty()) {
			abort(mc);
			return;
		}
		itemBuf = new ArrayList<>();
		mc.player.connection.sendCommand(cmd);
		resetPage();
	}

	private void resetPage() {
		cycleTicks = 0;
		pagesRead = 0;
		waitTicks = 0;
		lastSig = null;
		seenTitle = null;
		clickCooldown = 10;
	}

	/** Called when the pages of the current item (or of the full scan) have been read. */
	private void donePages(Minecraft mc) {
		if (!perItem) {
			finish(mc);
			return;
		}
		// Keep only the highest orders of this item.
		itemBuf.sort(Comparator.comparingDouble((OrderEntry e) -> e.price()).reversed());
		int n = Math.min(keepTop.asInt(), itemBuf.size());
		for (int i = 0; i < n; i++) building.add(itemBuf.get(i));
		itemBuf = new ArrayList<>();

		if (queue.isEmpty()) {
			finish(mc);
			return;
		}
		if (mc.player != null) mc.player.closeContainer();
		awaitingNext = true;
		clickCooldown = 8;
	}

	/** The menu for the current item never showed up. Skip it (per-item) or give up (full scan). */
	private void itemFailed(Minecraft mc) {
		if (!perItem) {
			abort(mc);
			return;
		}
		if (pagesRead == 0 && failMessages++ == 0) {
			OrdersUtil.say(mc, "§e[DonutUtils] No menu opened for \"" + ItemCatalog.name(current)
					+ "\". Check the \"Search command\" setting (it ran: "
					+ itemCommand.get().replace("{item}", BuiltInRegistries.ITEM.getKey(current).getPath().replace('_', ' ')) + ").");
		}
		donePages(mc);
	}

	private void finish(Minecraft mc) {
		results = building;
		building = new ArrayList<>();
		lastScan = System.currentTimeMillis();
		close(mc);
		scheduleNext();
		if (results.isEmpty() && mc.player != null) {
			OrdersUtil.say(mc, "§e[DonutUtils] Scan finished but no order prices were found. Turn on "
					+ "\"Debug: dump menus to chat\" in the Order Prices settings and scan again to see the menu.");
		}
	}

	private void abort(Minecraft mc) {
		if (mc != null && mc.player != null && scanning && !perItem && pagesRead == 0) {
			if (seenTitle != null) {
				OrdersUtil.say(mc, "§e[DonutUtils] The menu title was \"" + seenTitle + "\", which doesn't contain \""
						+ listTitle.get() + "\". Change \"Orders menu title contains\" in the Order Prices settings.");
			} else {
				OrdersUtil.say(mc, "§e[DonutUtils] The orders menu never opened. Check the \"Orders command\" setting.");
			}
		}
		close(mc);
		building = new ArrayList<>();
		scheduleNext();
	}

	private void close(Minecraft mc) {
		if (mc != null && mc.player != null && scanning && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
			mc.player.closeContainer();
		}
		scanning = false;
		requested = false;
		awaitingNext = false;
		queue.clear();
		current = null;
		idleCooldown = 20;
		ModuleManager.release(this);
		// Go back to the screen the scan was started from.
		Screen back = returnScreen;
		returnScreen = null;
		if (back != null && mc != null && mc.player != null) mc.gui.setScreen(back);
	}

	private void scheduleNext() {
		long secs = Math.max(10, interval.asInt());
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
