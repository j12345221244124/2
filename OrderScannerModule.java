package com.donututils.module;

import com.donututils.Config;
import com.donututils.gui.ItemPickerScreen;
import com.donututils.gui.OrderBrowserScreen;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.ChoiceSetting;
import com.donututils.setting.NumSetting;
import com.donututils.setting.TextSetting;
import com.donututils.util.ItemCatalog;
import com.donututils.util.ItemCategory;
import com.donututils.util.OrdersUtil;
import com.donututils.util.PriceParser;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import net.fabricmc.loader.api.FabricLoader;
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
 * It searches the orders of each item one at a time (/order <name>), reads the results, keeps only
 * orders of exactly that item and remembers the highest ones. It searches the items you picked,
 * or every item in the game if "Search every item" is on.
 */
public class OrderScannerModule extends Module implements ItemSelection {
	/** True = Auction Prices (cheapest listings via /ah), false = Order Prices (highest orders). */
	public final boolean auction;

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
	public final BoolSetting scanAll = new BoolSetting("Search every item in the game", false);
	public final ChoiceSetting scanCategory = new ChoiceSetting("Item group to search (overrides picked items)",
			ItemCategory.labels(), 0);
	public final BoolSetting plainOnly = new BoolSetting("Only items without enchants", true);
	public final TextSetting itemCommand;
	public final TextSetting fallbackCommand;
	public final NumSetting keepTop;
	public final NumSetting itemPages = new NumSetting("Pages read per item", 3, 1);
	public final NumSetting gap = new NumSetting("Delay between searches (ticks)", 10, 4);
	public final NumSetting interval = new NumSetting("Auto-scan every (seconds, 0 = off)", 300, 0);
	public final NumSetting clickDelay = new NumSetting("Click delay (ticks)", 4, 1);
	public final TextSetting nextText = new TextSetting("Next-page button contains", "next");
	public final BoolSetting debug = new BoolSetting("Debug: dump menus to chat", false);

	// Price viewer preferences (saved with the config so they survive a restart).
	public int viewSort;
	/** 0 = average of the top 5, 1 = the single best (highest order / cheapest listing). */
	public int viewMetric;
	public boolean viewGrouped = true;
	public boolean viewWatchOnly;
	public int viewCategory;
	public String viewSearch = "";
	public String viewMin = "";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private final Path resultsFile;

	private boolean requested;
	private boolean awaitingNext;
	private boolean retrying;
	/** 0 = first search command, 1 = the retry command. */
	private int variant;
	/** Screen to go back to when a manually requested scan is done (the menu or the viewer). */
	private Screen returnScreen;
	private long nextScanAt;
	private int cycleTicks, totalTicks, maxTotal, clickCooldown, idleCooldown, pagesRead, waitTicks;
	private int queueTotal, doneCount, failMessages, lastDumpSync = -1;
	private String lastSig;
	private Item current;
	private final List<Item> queue = new ArrayList<>();
	private List<OrderEntry> building = new ArrayList<>();
	private List<OrderEntry> itemBuf = new ArrayList<>();

	public OrderScannerModule(boolean auction) {
		super(auction ? "Auction Prices" : "Order Prices",
				auction ? "Searches the auction house (/ah) for each item you pick (or every item) and shows the cheapest listings, per item."
						: "Searches the orders of each item you pick (or every item) and shows the highest prices, with the average of the top ones.");
		this.auction = auction;
		this.resultsFile = FabricLoader.getInstance().getConfigDir()
				.resolve(auction ? "donututils-auction.json" : "donututils-orders.json");
		this.itemCommand = new TextSetting("Search command", auction ? "ah {name}" : "order {name}");
		this.fallbackCommand = new TextSetting("Retry with (picked items only)", auction ? "ah {item}" : "order {item}");
		this.keepTop = new NumSetting(auction ? "Cheapest listings kept per item" : "Highest orders kept per item", 5, 1);
		if (auction) viewSort = 1; // lowest price first
		settings.add(view);
		settings.add(scanNow);
		settings.add(pick);
		settings.add(scanAll);
		settings.add(scanCategory);
		settings.add(plainOnly);
		settings.add(itemCommand);
		settings.add(fallbackCommand);
		settings.add(keepTop);
		settings.add(itemPages);
		settings.add(gap);
		settings.add(interval);
		settings.add(clickDelay);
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
		return auction ? "Highlight at or below (each)" : "Highlight at (each)";
	}

	@Override
	public String selectionTitle() {
		return "Items to check";
	}

	/** "done/total" while a scan runs, otherwise null. Shown in the top-left corner of the screen. */
	public String progress() {
		return scanning ? doneCount + "/" + queueTotal : null;
	}

	@Override
	public String status() {
		if (scanning) {
			if (current == null) return "Scanning...";
			return "Searching " + ItemCatalog.name(current) + " (" + (queueTotal - queue.size()) + "/" + queueTotal + ")";
		}
		if (requested) return "Scan starting...";
		if (lastScan > 0) {
			return "Last scan " + OrdersUtil.ago(System.currentTimeMillis() - lastScan) + ": "
					+ results.size() + " orders";
		}
		if (!searchesGroup() && items.isEmpty()) return "Pick items to check, or choose an item group";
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
			boolean autoOk = interval.get() > 0 && System.currentTimeMillis() >= nextScanAt && screen == null
					&& (searchesGroup() || !items.isEmpty());
			if (idleCooldown <= 0 && (manualOk || autoOk)) start(mc);
			return;
		}

		if (++totalTicks > maxTotal) {
			abort(mc);
			return;
		}

		// Between two searches: make sure the menu is closed first.
		if (awaitingNext) {
			if (container) {
				mc.player.closeContainer();
				return;
			}
			if (clickCooldown > 0) return;
			if (retrying) {
				retrying = false;
				awaitingNext = false;
				sendCurrent(mc);
			} else {
				startNext(mc);
			}
			return;
		}

		if (++cycleTicks > 300) {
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

		// Only orders of exactly the item we searched for.
		for (int i = 0; i < size; i++) {
			ItemStack st = gm.slots.get(i).getItem();
			if (st.isEmpty() || st.getItem() != current) continue;
			if (plainOnly.get() && st.isEnchanted()) continue; // skip enchanted items
			List<String> lines = OrdersUtil.textLines(st);
			OptionalDouble price = PriceParser.findPrice(lines);
			if (price.isEmpty()) continue;
			double each = price.getAsDouble();
			// Auction listings show the price of the whole stack unless the lore says "each"/"per".
			if (auction && st.getCount() > 1 && !perItem(lines)) each /= st.getCount();
			itemBuf.add(new OrderEntry(st.getItem(), st.getHoverName().getString(), each, pagesRead, i));
		}

		if (pagesRead < itemPages.asInt()) {
			int next = OrdersUtil.findButton(gm, size, nextText.get());
			if (next >= 0) {
				mc.gameMode.handleContainerInput(gm.containerId, next, 0, ContainerInput.PICKUP, mc.player);
				clickCooldown = delay * 3;
				return;
			}
		}
		donePages(mc);
	}

	/** True when the scan covers a whole group of items (everything, or only blocks / misc / farmable) instead of your picked list. */
	private boolean searchesGroup() {
		return scanAll.get() || ItemCategory.of(scanCategory.get()) != ItemCategory.ALL;
	}

	private static boolean perItem(List<String> lines) {
		for (String l : lines) {
			String low = l.toLowerCase();
			if (low.contains("each") || low.contains(" per ")) return true;
		}
		return false;
	}

	private void start(Minecraft mc) {
		queue.clear();
		if (searchesGroup()) {
			ItemCategory cat = ItemCategory.of(scanCategory.get());
			for (Item it : ItemCatalog.all()) {
				if (ItemCatalog.isOrderable(it) && cat.accepts(it)) queue.add(it);
			}
		} else {
			for (Identifier id : items.keySet()) {
				Item it = ItemCatalog.byId(id);
				if (it != null) queue.add(it);
			}
		}
		if (queue.isEmpty()) {
			requested = false;
			OrdersUtil.say(mc, "§e[DonutUtils] Nothing to search. Pick items in the " + name + " settings, "
					+ "or turn on \"Search every item in the game\".");
			Screen back = returnScreen;
			returnScreen = null;
			if (back != null) mc.gui.setScreen(back);
			idleCooldown = 40;
			return;
		}
		if (!ModuleManager.acquire(this)) return; // another module is using the orders menu

		queueTotal = queue.size();
		doneCount = 0;
		scanning = true;
		requested = false;
		awaitingNext = false;
		retrying = false;
		failMessages = 0;
		totalTicks = 0;
		maxTotal = queueTotal * 700 + 200;
		building = new ArrayList<>();
		itemBuf = new ArrayList<>();
		startNext(mc);
	}

	/** Searches the next item in the queue. */
	private void startNext(Minecraft mc) {
		awaitingNext = false;
		if (queue.isEmpty()) {
			finish(mc);
			return;
		}
		current = queue.remove(0);
		variant = 0;
		sendCurrent(mc);
	}

	/** The search command for the current item, using the first or the retry template. */
	private String commandFor(Item item, int which) {
		String template = which == 0 ? itemCommand.get() : fallbackCommand.get();
		String id = BuiltInRegistries.ITEM.getKey(item).getPath();
		return template
				.replace("{item}", id.replace('_', ' '))
				.replace("{id}", id)
				.replace("{name}", ItemCatalog.name(item))
				.trim().replaceFirst("^/", "");
	}

	private void sendCurrent(Minecraft mc) {
		String cmd = commandFor(current, variant);
		if (cmd.isEmpty()) {
			abort(mc);
			return;
		}
		itemBuf = new ArrayList<>();
		mc.player.connection.sendCommand(cmd);
		cycleTicks = 0;
		pagesRead = 0;
		waitTicks = 0;
		lastSig = null;
		clickCooldown = 10;
	}

	/** Called when the pages of the current item's search have been read. */
	private void donePages(Minecraft mc) {
		// Nothing found with the first spelling: for picked items, try the retry command once.
		if (itemBuf.isEmpty() && variant == 0 && !searchesGroup() && !fallbackCommand.get().isBlank()
				&& !commandFor(current, 1).equals(commandFor(current, 0))) {
			variant = 1;
			retrying = true;
			awaitingNext = true;
			clickCooldown = Math.max(4, gap.asInt());
			if (mc.player != null) mc.player.closeContainer();
			return;
		}

		// Keep only the best entries of this item: highest orders, or cheapest listings.
		Comparator<OrderEntry> byPrice = Comparator.comparingDouble((OrderEntry e) -> e.price());
		itemBuf.sort(auction ? byPrice : byPrice.reversed());
		int n = Math.min(keepTop.asInt(), itemBuf.size());
		for (int i = 0; i < n; i++) building.add(itemBuf.get(i));
		itemBuf = new ArrayList<>();
		doneCount++;

		if (queue.isEmpty()) {
			finish(mc);
			return;
		}
		if (mc.player != null) mc.player.closeContainer();
		awaitingNext = true;
		clickCooldown = Math.max(4, gap.asInt());
	}

	/** No menu opened for the current search. Tell the player once, then move on. */
	private void itemFailed(Minecraft mc) {
		if (pagesRead == 0 && failMessages++ == 0) {
			OrdersUtil.say(mc, "§e[DonutUtils] No menu opened after \"/" + commandFor(current, variant)
					+ "\". Check the \"Search command\" setting.");
		}
		donePages(mc);
	}

	private void finish(Minecraft mc) {
		results = building;
		building = new ArrayList<>();
		lastScan = System.currentTimeMillis();
		saveResults();
		close(mc);
		scheduleNext();
		if (results.isEmpty() && mc.player != null) {
			OrdersUtil.say(mc, "§e[DonutUtils] Scan finished but no prices were found. Turn on "
					+ "\"Debug: dump menus to chat\" in the " + name + " settings and scan again to see the menu.");
		}
	}

	private void abort(Minecraft mc) {
		close(mc);
		building = new ArrayList<>();
		itemBuf = new ArrayList<>();
		scheduleNext();
	}

	private void close(Minecraft mc) {
		if (mc != null && mc.player != null && scanning && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
			mc.player.closeContainer();
		}
		scanning = false;
		requested = false;
		awaitingNext = false;
		retrying = false;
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
		JsonObject v = new JsonObject();
		v.addProperty("sort", viewSort);
		v.addProperty("metric", viewMetric);
		v.addProperty("grouped", viewGrouped);
		v.addProperty("watchOnly", viewWatchOnly);
		v.addProperty("category", viewCategory);
		v.addProperty("search", viewSearch);
		v.addProperty("min", viewMin);
		o.add("viewer", v);
	}

	@Override
	protected void readExtra(JsonObject o) {
		items.clear();
		if (o.has("items") && o.get("items").isJsonObject()) {
			for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("items").entrySet()) {
				Identifier id = Identifier.tryParse(e.getKey());
				if (id != null && BuiltInRegistries.ITEM.containsKey(id)) items.put(id, e.getValue().getAsDouble());
			}
		}
		if (o.has("viewer") && o.get("viewer").isJsonObject()) {
			JsonObject v = o.getAsJsonObject("viewer");
			try {
				if (v.has("sort")) viewSort = v.get("sort").getAsInt();
				if (v.has("metric")) viewMetric = v.get("metric").getAsInt();
				if (v.has("grouped")) viewGrouped = v.get("grouped").getAsBoolean();
				if (v.has("watchOnly")) viewWatchOnly = v.get("watchOnly").getAsBoolean();
				if (v.has("category")) viewCategory = v.get("category").getAsInt();
				if (v.has("search")) viewSearch = v.get("search").getAsString();
				if (v.has("min")) viewMin = v.get("min").getAsString();
			} catch (Exception ignored) {
				// keep defaults for anything unreadable
			}
		}
		loadResults();
		// After a restart, wait out the rest of the interval instead of scanning immediately.
		long secs = Math.max(10, interval.asInt());
		nextScanAt = Math.max(System.currentTimeMillis() + 15000, lastScan + secs * 1000L);
	}

	/** Saves the latest scan to its own file so the viewer is filled after a restart. */
	private void saveResults() {
		JsonObject root = new JsonObject();
		root.addProperty("lastScan", lastScan);
		JsonArray arr = new JsonArray();
		for (OrderEntry e : results) {
			JsonObject r = new JsonObject();
			r.addProperty("id", BuiltInRegistries.ITEM.getKey(e.item()).toString());
			r.addProperty("name", e.name());
			r.addProperty("price", e.price());
			r.addProperty("page", e.page());
			r.addProperty("slot", e.slot());
			arr.add(r);
		}
		root.add("results", arr);
		try {
			Files.writeString(resultsFile, GSON.toJson(root));
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	private void loadResults() {
		if (!Files.exists(resultsFile)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(resultsFile)).getAsJsonObject();
			List<OrderEntry> list = new ArrayList<>();
			for (JsonElement el : root.getAsJsonArray("results")) {
				JsonObject r = el.getAsJsonObject();
				Identifier id = Identifier.tryParse(r.get("id").getAsString());
				if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
				Item item = BuiltInRegistries.ITEM.getValue(id);
				list.add(new OrderEntry(item, r.get("name").getAsString(), r.get("price").getAsDouble(),
						r.get("page").getAsInt(), r.get("slot").getAsInt()));
			}
			results = list;
			lastScan = root.has("lastScan") ? root.get("lastScan").getAsLong() : 0;
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
}
