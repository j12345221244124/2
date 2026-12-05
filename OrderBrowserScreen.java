package com.donututils.gui;

import com.donututils.module.OrderEntry;
import com.donututils.module.OrderScannerModule;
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

/** Browse the prices found by the Order Prices module: sort, filter, group by item. */
public class OrderBrowserScreen extends Screen {
	private enum Sort {
		HIGH("Highest price"), LOW("Lowest price"), NAME("Item name");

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
		double price;
		int count;
		int page;
		int slot;
		boolean hot;

		Row(Item item, String name, double price, int count, int page, int slot) {
			this.item = item;
			this.name = name;
			this.price = price;
			this.count = count;
			this.page = page;
			this.slot = slot;
		}
	}

	private static final int LEFT = 16;
	private static final int ROW_H = 22;
	private static final int HEAD_H = 20;

	// Remembered between openings.
	private static Sort sort = Sort.HIGH;
	private static boolean grouped = false;
	private static boolean watchOnly = false;
	private static String lastSearch = "";
	private static String lastMin = "";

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
		super(Component.literal("Order prices"));
		this.parent = parent;
		this.module = module;
	}

	@Override
	protected void init() {
		search = new EditBox(font, LEFT, 28, 150, 20, Component.literal("Search"));
		search.setHint(Component.literal("Search item..."));
		search.setValue(lastSearch);
		search.setResponder(s -> {
			lastSearch = s;
			scroll = 0;
			rebuild();
		});
		addRenderableWidget(search);

		minBox = new EditBox(font, LEFT + 156, 28, 84, 20, Component.literal("Min price"));
		minBox.setHint(Component.literal("Min $"));
		minBox.setValue(lastMin);
		minBox.setResponder(s -> {
			lastMin = s;
			scroll = 0;
			rebuild();
		});
		addRenderableWidget(minBox);

		btns.clear();
		Ui.Btn scan = new Ui.Btn(() -> module.scanning ? "Scanning..." : "Scan now", true, module::requestScan);
		scan.enabled = () -> !module.scanning;
		scan.w = font.width("Scanning...") + 22;
		Ui.Btn sortB = new Ui.Btn(() -> "Sort: " + sort.label, false, () -> {
			sort = sort.next();
			rebuild();
		});
		sortB.w = font.width("Sort: Highest price") + 18;
		Ui.Btn viewB = new Ui.Btn(() -> "View: " + (grouped ? "Best per item" : "All orders"), false, () -> {
			grouped = !grouped;
			scroll = 0;
			rebuild();
		});
		viewB.w = font.width("View: Best per item") + 18;
		Ui.Btn watchB = new Ui.Btn(() -> "Watchlist only: " + (watchOnly ? "ON" : "OFF"), false, () -> {
			watchOnly = !watchOnly;
			scroll = 0;
			rebuild();
		});
		watchB.w = font.width("Watchlist only: OFF") + 18;
		Ui.Btn itemsB = new Ui.Btn(() -> "Items...", false,
				() -> minecraft.gui.setScreen(new ItemPickerScreen(this, module)));
		Ui.Btn backB = new Ui.Btn(() -> "Back", false, this::onClose);
		btns.add(scan);
		btns.add(sortB);
		btns.add(viewB);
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

		String q = search.getValue().toLowerCase().trim();
		Double minD = PriceParser.parseInput(minBox.getValue());
		double min = minD == null ? 0 : minD;
		boolean useWatch = watchOnly && !module.items.isEmpty();

		Map<Item, Row> best = new LinkedHashMap<>();
		for (OrderEntry e : seen) {
			Identifier id = BuiltInRegistries.ITEM.getKey(e.item());
			if (e.price() < min) continue;
			if (!q.isEmpty() && !e.name().toLowerCase().contains(q) && !id.getPath().contains(q)) continue;
			if (useWatch && !module.items.containsKey(id)) continue;
			if (grouped) {
				Row r = best.get(e.item());
				if (r == null) {
					best.put(e.item(), new Row(e.item(), e.name(), e.price(), 1, e.page(), e.slot()));
				} else {
					r.count++;
					if (e.price() > r.price) {
						r.price = e.price();
						r.page = e.page();
						r.slot = e.slot();
					}
				}
			} else {
				rows.add(new Row(e.item(), e.name(), e.price(), 1, e.page(), e.slot()));
			}
		}
		if (grouped) rows.addAll(best.values());

		for (Row r : rows) {
			Double th = module.items.get(BuiltInRegistries.ITEM.getKey(r.item));
			r.hot = th != null && r.price >= th;
		}

		switch (sort) {
			case HIGH -> rows.sort(Comparator.comparingDouble((Row r) -> r.price).reversed());
			case LOW -> rows.sort(Comparator.comparingDouble((Row r) -> r.price));
			case NAME -> rows.sort(Comparator.comparing((Row r) -> r.name.toLowerCase())
					.thenComparing(Comparator.comparingDouble((Row r) -> r.price).reversed()));
		}

		if (rows.isEmpty()) {
			summary = "";
		} else {
			double hi = Double.NEGATIVE_INFINITY;
			double lo = Double.POSITIVE_INFINITY;
			double sum = 0;
			for (Row r : rows) {
				hi = Math.max(hi, r.price);
				lo = Math.min(lo, r.price);
				sum += r.price;
			}
			summary = rows.size() + " shown of " + seen.size() + "     highest $" + OrdersUtil.money(hi)
					+ "     lowest $" + OrdersUtil.money(lo) + "     average $" + OrdersUtil.money(sum / rows.size());
		}
		int maxScroll = Math.max(0, rows.size() - rowsVisible);
		scroll = Math.max(0, Math.min(maxScroll, scroll));
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		if (module.results != seen) rebuild(); // a scan just finished

		Ui.text(g, font, "Order prices", LEFT, 10, Ui.ACCENT);
		String status = module.status();
		if (status != null) Ui.textRight(g, font, status, width - LEFT, 10, module.scanning ? Ui.GOLD : Ui.MUTED);

		for (Ui.Btn b : btns) b.draw(g, font, mx, my);

		// Table card
		Ui.card(g, cardX, cardY, cardW, cardH);
		Ui.rect(g, cardX + 1, cardY + 1, cardW - 2, HEAD_H - 1, Ui.PANEL_ALT);
		int rankX = cardX + 10;
		int iconX = cardX + 38;
		int nameX = cardX + 62;
		int priceRight = cardX + cardW - 16;
		int midRight = cardX + cardW - 130;
		Ui.text(g, font, "#", rankX, cardY + 6, Ui.MUTED);
		Ui.text(g, font, "Item", nameX, cardY + 6, Ui.MUTED);
		Ui.textRight(g, font, grouped ? "Orders" : "Location", midRight, cardY + 6, Ui.MUTED);
		Ui.textRight(g, font, "Price each", priceRight, cardY + 6, Ui.MUTED);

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
			if (sort == Sort.HIGH) {
				if (idx == 0) rankColor = Ui.GOLD;
				else if (idx == 1) rankColor = Ui.SILVER;
				else if (idx == 2) rankColor = Ui.BRONZE;
			}
			Ui.text(g, font, String.valueOf(idx + 1), rankX, y + 7, rankColor);
			g.item(r.item.getDefaultInstance(), iconX, y + 3);

			String mid = grouped ? r.count + (r.count == 1 ? " order" : " orders") : "page " + r.page + ", slot " + r.slot;
			int midW = font.width(mid);
			Ui.text(g, font, Ui.trim(font, r.name, midRight - midW - nameX - 14), nameX, y + 7, Ui.TEXT);
			Ui.textRight(g, font, mid, midRight, y + 7, Ui.MUTED);
			Ui.textRight(g, font, "$" + OrdersUtil.money(r.price), priceRight, y + 7, r.hot ? Ui.GREEN : Ui.TEXT);
		}

		if (rows.isEmpty()) {
			String line1;
			String line2;
			if (module.results.isEmpty()) {
				line1 = module.scanning ? "Scanning /orders..." : "No order data yet";
				line2 = module.scanning ? "Results appear here when the scan finishes" : "Press Scan now to read the orders";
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
			Ui.textRight(g, font, "Green rows = at or above your highlight price", width - LEFT, height - 16, Ui.GREEN);
		}

		if (hovered != null) {
			String tip = hovered.name + "  $" + OrdersUtil.money(hovered.price) + " each  (" + OrdersUtil.compact(hovered.price) + ")";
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
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
