package com.donututils.gui;

import com.donututils.module.OrderEntry;
import com.donututils.module.OrderScannerModule;
import com.donututils.util.ItemCatalog;
import com.donututils.util.ItemCategory;
import com.donututils.Config;
import com.donututils.util.OrdersUtil;
import com.donututils.util.PriceParser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/**
 * Browse the prices found by the Order Prices module.
 * "Per item" view: one line per item with its order count, best price and the average of its 5 highest orders.
 * "All orders" view: every single order.
 */
public class OrderBrowserScreen extends Screen {
	private enum Sort {
		HIGH("Highest price"), LOW("Lowest price"), NAME("Item name"), FARM("Farmable first");

		final String label;

		Sort(String label) {
			this.label = label;
		}

		Sort next() {
			Sort[] all = values();
			return all[(ordinal() + 1) % all.length];
		}
	}

	/** One line of the table. */
	private static final class Row {
		final Item item;
		final String name;
		double best;   // highest price of this item
		double avg5;   // average of the (up to) 5 highest prices
		int count;     // number of orders (0 = none found)
		int page;
		int slot;
		boolean hot;
		boolean exact;

		Row(Item item, String name, double best, double avg5, int count, int page, int slot) {
			this.item = item;
			this.name = name;
			this.best = best;
			this.avg5 = avg5;
			this.count = count;
			this.page = page;
			this.slot = slot;
		}

		/** The number rows are sorted and highlighted by. */
		double metric(boolean grouped, boolean useAvg) {
			return grouped && useAvg ? avg5 : best;
		}
	}

	private static final int LEFT = 16;
	private static final int ROW_H = 22;
	private static final int HEAD_H = 20;

	private final Screen parent;
	private final OrderScannerModule module;
	private final List<Ui.Btn> btns = new ArrayList<>();
	private final List<Row> rows = new ArrayList<>();
	private List<OrderEntry> seen;
	private String summary = "";
	private EditBox search;
	private EditBox minBox;
	private int scroll;
	private int cardX, cardY, cardW, cardH, rowsVisible;

	public OrderBrowserScreen(Screen parent, OrderScannerModule module) {
		super(Component.literal(module.auction ? "Auction prices" : "Order prices"));
		this.parent = parent;
		this.module = module;
	}

	// Viewer preferences live in the module so they are saved to disk.
	private Sort sort() {
		Sort[] v = Sort.values();
		return v[Math.floorMod(module.viewSort, v.length)];
	}

	private String valueLabel() {
		if (module.viewMetric == 0) return module.auction ? "Average of cheapest 5" : "Average of top 5";
		return module.auction ? "Cheapest listing" : "Highest order";
	}

	private ItemCategory category() {
		return ItemCategory.of(module.viewCategory);
	}

	@Override
	protected void init() {
		search = new EditBox(font, LEFT, 28, 150, 20, Component.literal("Search"));
		search.setHint(Component.literal("Search item..."));
		search.setValue(module.viewSearch);
		search.setResponder(s -> {
			module.viewSearch = s;
			scroll = 0;
			rebuild();
		});
		addRenderableWidget(search);

		minBox = new EditBox(font, LEFT + 156, 28, 84, 20, Component.literal("Min price"));
		minBox.setHint(Component.literal("Min $"));
		minBox.setValue(module.viewMin);
		minBox.setResponder(s -> {
			module.viewMin = s;
			scroll = 0;
			rebuild();
		});
		addRenderableWidget(minBox);

		btns.clear();
		Ui.Btn scan = new Ui.Btn(() -> module.scanning ? "Scanning..." : "Scan now", true,
				() -> module.requestScan(this));
		scan.enabled = () -> !module.scanning;
		scan.w = font.width("Scanning...") + 22;
		Ui.Btn sortB = new Ui.Btn(() -> "Sort: " + sort().label, false, () -> {
			module.viewSort = sort().next().ordinal();
			Config.save();
			rebuild();
		});
		sortB.w = font.width("Sort: Highest price") + 18;
		Ui.Btn viewB = new Ui.Btn(() -> "View: " + (module.viewGrouped ? "Per item" : "All orders"), false, () -> {
			module.viewGrouped = !module.viewGrouped;
			Config.save();
			scroll = 0;
			rebuild();
		});
		viewB.w = font.width("View: All orders") + 18;
		Ui.Btn valB = new Ui.Btn(() -> "Value: " + valueLabel(), false, () -> {
			module.viewMetric = module.viewMetric == 0 ? 1 : 0;
			Config.save();
			rebuild();
		});
		valB.w = Math.max(font.width("Value: Average of top 5"), font.width("Value: Average of cheapest 5")) + 18;
		Ui.Btn watchB = new Ui.Btn(() -> "Watchlist only: " + (module.viewWatchOnly ? "ON" : "OFF"), false, () -> {
			module.viewWatchOnly = !module.viewWatchOnly;
			Config.save();
			scroll = 0;
			rebuild();
		});
		watchB.w = font.width("Watchlist only: OFF") + 18;
		Ui.Btn catB = new Ui.Btn(() -> "Show: " + category().label, false, () -> {
			module.viewCategory = (module.viewCategory + 1) % ItemCategory.values().length;
			Config.save();
			scroll = 0;
			rebuild();
		});
		int catW = 0;
		for (ItemCategory c : ItemCategory.values()) catW = Math.max(catW, font.width("Show: " + c.label));
		catB.w = catW + 18;
		Ui.Btn itemsB = new Ui.Btn(() -> "Items...", false,
				() -> minecraft.gui.setScreen(new ItemPickerScreen(this, module)));
		Ui.Btn backB = new Ui.Btn(() -> "Back", false, this::onClose);
		btns.add(scan);
		btns.add(sortB);
		btns.add(viewB);
		btns.add(valB);
		btns.add(catB);
		btns.add(watchB);
		btns.add(itemsB);
		btns.add(backB);
		int bottom = Ui.flow(btns, font, LEFT + 248, 28, width - LEFT, LEFT, 4);

		cardX = LEFT;
		cardY = bottom + 8;
		cardW = width - 2 * LEFT;
		cardH = Math.max(60, height - cardY - 26);
		rowsVisible = Math.max(1, (cardH - HEAD_H - 4) / ROW_H);

		rebuild();
	}

	/** Re-applies search, filters and sorting to the latest scan results. */
	private void rebuild() {
		if (search == null || minBox == null) return;
		rows.clear();
		seen = module.results;

		String q = search.getValue().trim();
		Double minD = PriceParser.parseInput(minBox.getValue());
		double min = minD == null ? 0 : minD;
		boolean useWatch = module.viewWatchOnly && !module.items.isEmpty();
		boolean grouped = module.viewGrouped;
		boolean useAvg = module.viewMetric == 0;
		ItemCategory cat = category();

		Map<Item, List<OrderEntry>> groups = new LinkedHashMap<>();
		for (OrderEntry e : seen) {
			Item item = e.item();
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (e.price() < min) continue;
			if (!cat.accepts(item)) continue;
			if (!ItemCatalog.matches(q, ItemCatalog.name(item), id.getPath())) continue;
			if (useWatch && !module.items.containsKey(id)) continue;
			if (grouped) {
				groups.computeIfAbsent(item, k -> new ArrayList<>()).add(e);
			} else {
				rows.add(new Row(item, ItemCatalog.name(item), e.price(), e.price(), 1, e.page(), e.slot()));
			}
		}

		if (grouped) {
			for (Map.Entry<Item, List<OrderEntry>> g : groups.entrySet()) {
				List<OrderEntry> list = new ArrayList<>(g.getValue());
				Comparator<OrderEntry> byPrice = Comparator.comparingDouble((OrderEntry o) -> o.price());
				list.sort(module.auction ? byPrice : byPrice.reversed());
				int n = Math.min(5, list.size());
				double sum = 0;
				for (int i = 0; i < n; i++) sum += list.get(i).price();
				OrderEntry top = list.get(0);
				rows.add(new Row(g.getKey(), ItemCatalog.name(g.getKey()), top.price(), sum / n,
						list.size(), top.page(), top.slot()));
			}
			// Watchlist items that had no orders show up too, at the bottom.
			if (useWatch && min <= 0) {
				for (Identifier id : module.items.keySet()) {
					Item item = ItemCatalog.byId(id);
					if (item == null || groups.containsKey(item) || !cat.accepts(item)) continue;
					if (!ItemCatalog.matches(q, ItemCatalog.name(item), id.getPath())) continue;
					rows.add(new Row(item, ItemCatalog.name(item), 0, 0, 0, 0, 0));
				}
			}
		}

		for (Row r : rows) {
			Double th = module.items.get(BuiltInRegistries.ITEM.getKey(r.item));
			r.hot = r.count > 0 && th != null
					&& (module.auction ? r.metric(grouped, useAvg) <= th : r.metric(grouped, useAvg) >= th);
			r.exact = !q.isEmpty() && ItemCatalog.exact(q, r.name);
		}

		Comparator<Row> main = switch (sort()) {
			case FARM -> Comparator.comparingInt((Row r) -> ItemCategory.isFarmable(r.item) ? 0 : 1)
					.thenComparing(Comparator.comparingDouble((Row r) -> r.metric(grouped, useAvg)).reversed());
			case HIGH -> Comparator.comparingDouble((Row r) -> r.metric(grouped, useAvg)).reversed();
			case LOW -> Comparator.comparingDouble((Row r) -> r.metric(grouped, useAvg));
			case NAME -> Comparator.comparing((Row r) -> r.name.toLowerCase());
		};
		// Items with no orders go last, an exact name match goes first, then the chosen sort.
		Comparator<Row> cmp = Comparator.comparingInt((Row r) -> r.count == 0 ? 1 : 0);
		if (!q.isEmpty()) cmp = cmp.thenComparingInt((Row r) -> r.exact ? 0 : 1);
		rows.sort(cmp.thenComparing(main));

		summary = buildSummary(grouped, useAvg);
		int maxScroll = Math.max(0, rows.size() - rowsVisible);
		scroll = Math.max(0, Math.min(maxScroll, scroll));
	}

	private String buildSummary(boolean grouped, boolean useAvg) {
		int withOrders = 0;
		int orders = 0;
		double hi = Double.NEGATIVE_INFINITY;
		double lo = Double.POSITIVE_INFINITY;
		for (Row r : rows) {
			if (r.count == 0) continue;
			withOrders++;
			orders += r.count;
			hi = Math.max(hi, r.metric(grouped, useAvg));
			lo = Math.min(lo, r.metric(grouped, useAvg));
		}
		if (withOrders == 0) return "";
		String what = grouped && useAvg ? "avg" : "price";
		String noun = module.auction ? "listings" : "orders";
		if (grouped) {
			return withOrders + " items     " + orders + " " + noun + "     highest " + what + " $" + OrdersUtil.money(hi)
					+ "     lowest " + what + " $" + OrdersUtil.money(lo);
		}
		return orders + " " + noun + " shown of " + seen.size() + "     highest $" + OrdersUtil.money(hi)
				+ "     lowest $" + OrdersUtil.money(lo);
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (module.results != seen) rebuild(); // a scan just finished
		boolean grouped = module.viewGrouped;

		boolean useAvg = module.viewMetric == 0;
		String noun = module.auction ? "Listings" : "Orders";
		Ui.text(g, font, module.auction ? "Auction prices" : "Order prices", LEFT, 10, Ui.ACCENT);
		String status = module.status();
		if (status != null) {
			Ui.textRight(g, font, status, width - LEFT, 10, module.scanning ? Ui.GOLD : Ui.MUTED);
		}

		for (Ui.Btn b : btns) b.draw(g, font, mx, my);

		// Table card
		Ui.card(g, cardX, cardY, cardW, cardH);
		Ui.rect(g, cardX + 1, cardY + 1, cardW - 2, HEAD_H - 1, Ui.PANEL_ALT);
		int rankX = cardX + 10;
		int iconX = cardX + 38;
		int nameX = cardX + 62;
		int priceRight = cardX + cardW - 16;
		int bestRight = priceRight - 120;
		int ordersRight = bestRight - 110;
		int locRight = cardX + cardW - 130;
		Ui.text(g, font, "#", rankX, cardY + 6, Ui.MUTED);
		Ui.text(g, font, "Item", nameX, cardY + 6, Ui.MUTED);
		if (grouped) {
			Ui.textRight(g, font, noun, ordersRight, cardY + 6, Ui.MUTED);
			Ui.textRight(g, font, module.auction ? "Cheapest" : "Best", bestRight, cardY + 6, Ui.MUTED);
			Ui.textRight(g, font, module.auction ? "Avg of cheapest 5" : "Avg of top 5", priceRight, cardY + 6, Ui.MUTED);
		} else {
			Ui.textRight(g, font, "Location", locRight, cardY + 6, Ui.MUTED);
			Ui.textRight(g, font, "Price each", priceRight, cardY + 6, Ui.MUTED);
		}

		int top = cardY + HEAD_H;
		Row hovered = null;
		for (int i = 0; i < rowsVisible; i++) {
			int idx = scroll + i;
			if (idx >= rows.size()) break;
			Row r = rows.get(idx);
			int y = top + i * ROW_H;
			if (r.hot) Ui.rect(g, cardX + 1, y, cardW - 2, ROW_H, 0x405CE08A);
			else if (i % 2 == 1) Ui.rect(g, cardX + 1, y, cardW - 2, ROW_H, 0x12FFFFFF);
			if (Ui.inside(mx, my, cardX + 1, y, cardW - 2, ROW_H)) {
				Ui.rect(g, cardX + 1, y, cardW - 2, ROW_H, Ui.HOVER);
				hovered = r;
			}

			int rankColor = Ui.MUTED;
			if (sort() == (module.auction ? Sort.LOW : Sort.HIGH) && r.count > 0) {
				if (idx == 0) rankColor = Ui.GOLD;
				else if (idx == 1) rankColor = Ui.SILVER;
				else if (idx == 2) rankColor = Ui.BRONZE;
			}
			Ui.text(g, font, String.valueOf(idx + 1), rankX, y + 7, rankColor);
			g.item(r.item.getDefaultInstance(), iconX, y + 3);

			int nameMax = (grouped ? ordersRight - 40 : locRight - font.width("page 99, slot 99")) - nameX - 10;
			Ui.text(g, font, Ui.trim(font, r.name, nameMax), nameX, y + 7, r.count == 0 ? Ui.MUTED : Ui.TEXT);

			if (grouped) {
				if (r.count == 0) {
					Ui.textRight(g, font, "no orders", priceRight, y + 7, Ui.MUTED);
				} else {
					Ui.textRight(g, font, String.valueOf(r.count), ordersRight, y + 7, Ui.MUTED);
					Ui.textRight(g, font, "$" + OrdersUtil.money(r.best), bestRight, y + 7, Ui.SOFT);
					Ui.textRight(g, font, "$" + OrdersUtil.money(r.avg5), priceRight, y + 7, r.hot ? Ui.GREEN : Ui.TEXT);
				}
			} else {
				Ui.textRight(g, font, "page " + r.page + ", slot " + r.slot, locRight, y + 7, Ui.MUTED);
				Ui.textRight(g, font, "$" + OrdersUtil.money(r.best), priceRight, y + 7, r.hot ? Ui.GREEN : Ui.TEXT);
			}
		}

		if (rows.isEmpty()) {
			String line1;
			String line2;
			if (module.results.isEmpty()) {
				if (module.scanning) {
					line1 = module.auction ? "Scanning the auction house..." : "Scanning /orders...";
					line2 = "Results appear here when the scan finishes";
				} else if (module.lastScan > 0) {
					line1 = "The scan finished but found no prices";
					line2 = "Turn on Debug in the " + module.name + " settings and scan again to see the menu";
				} else {
					line1 = "No order data yet";
					line2 = "Press Scan now to read the orders";
				}
			} else {
				line1 = "No orders match your filters";
				line2 = "Clear the search or lower the minimum price";
			}
			Ui.textCenter(g, font, line1, cardX + cardW / 2, cardY + cardH / 2 - 10, Ui.SOFT);
			Ui.textCenter(g, font, line2, cardX + cardW / 2, cardY + cardH / 2 + 2, Ui.MUTED);
		}

		if (rows.size() > rowsVisible) {
			int trackH = cardH - HEAD_H - 6;
			int thumbH = Math.max(14, trackH * rowsVisible / rows.size());
			int maxScroll = rows.size() - rowsVisible;
			int thumbY = top + 2 + (trackH - thumbH) * scroll / maxScroll;
			Ui.rect(g, cardX + cardW - 6, top + 2, 3, trackH, Ui.PANEL_ALT);
			Ui.rect(g, cardX + cardW - 6, thumbY, 3, thumbH, Ui.ACCENT);
		}

		Ui.text(g, font, summary, LEFT, height - 16, Ui.SOFT);
		if (!module.items.isEmpty()) {
			Ui.textRight(g, font, module.auction ? "Green rows = at or below your highlight price" : "Green rows = at or above your highlight price", width - LEFT, height - 16, Ui.GREEN);
		}

		if (hovered != null && hovered.count > 0) {
			String tip;
			if (grouped) {
				tip = hovered.name + ": " + hovered.count + (module.auction ? " listings, cheapest $" : " orders, best $") + OrdersUtil.money(hovered.best)
						+ ", avg of " + (module.auction ? "cheapest " : "top ") + Math.min(5, hovered.count) + " $" + OrdersUtil.money(hovered.avg5)
						+ " (" + OrdersUtil.compact(hovered.avg5) + ")";
			} else {
				tip = hovered.name + "  $" + OrdersUtil.money(hovered.best) + " each  (" + OrdersUtil.compact(hovered.best) + ")";
			}
			g.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
		}
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() == 0) {
			for (Ui.Btn b : btns) {
				if (b.hit(event.x(), event.y())) {
					b.action.run();
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int maxScroll = Math.max(0, rows.size() - rowsVisible);
		scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(scrollY) * 2));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		Config.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
