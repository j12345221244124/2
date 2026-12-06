package com.donututils.gui;

import com.donututils.module.ItemSelection;
import com.donututils.util.ItemCatalog;
import com.donututils.util.OrdersUtil;
import com.donututils.util.PriceParser;
import java.util.ArrayList;
import java.util.HashMap;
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
import net.minecraft.world.item.Items;

/**
 * Pick items from a grid of every item in the game. The panel on the right lists what you
 * picked, with a price for each. Left-click selects, right-click sets the price.
 */
public class ItemPickerScreen extends Screen {
	private static final int CELL = 20;
	private static final int LEFT = 16;
	private static final int TOP = 58;
	private static final int SIDE_W = 210;
	private static final int SIDE_ROW = 20;

	private static List<Item> ALL;
	private static Map<Item, String> NAMES;
	private static Map<Identifier, Item> BY_ID;

	private final Screen parent;
	private final ItemSelection sel;
	private final List<Item> filtered = new ArrayList<>();
	private final List<Ui.Btn> btns = new ArrayList<>();
	private EditBox search;
	private EditBox priceField;
	private boolean selectedOnly;
	private int scrollRow;
	private int sideScroll;

	private int gx, gy, gw, gh, sx, sy, sw, sh, cols, rowsVis, sideVis;
	private boolean showSide;

	public ItemPickerScreen(Screen parent, ItemSelection sel) {
		super(Component.literal(sel.selectionTitle()));
		this.parent = parent;
		this.sel = sel;
	}

	private static void ensureCache() {
		if (ALL != null) return;
		ALL = new ArrayList<>();
		NAMES = new HashMap<>();
		BY_ID = new HashMap<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.AIR) continue;
			ALL.add(item);
			NAMES.put(item, item.getDefaultInstance().getHoverName().getString());
			BY_ID.put(BuiltInRegistries.ITEM.getKey(item), item);
		}
	}

	@Override
	protected void init() {
		ensureCache();

		search = new EditBox(font, LEFT, 30, 170, 20, Component.literal("Search"));
		search.setHint(Component.literal("Search items..."));
		search.setResponder(s -> refilter());
		addRenderableWidget(search);

		priceField = new EditBox(font, LEFT + 180, 30, 90, 20, Component.literal("Price"));
		priceField.setValue(PriceParser.format(sel.defaultPriceValue()));
		addRenderableWidget(priceField);

		btns.clear();
		Ui.Btn only = new Ui.Btn(() -> "Selected only: " + (selectedOnly ? "ON" : "OFF"), false, () -> {
			selectedOnly = !selectedOnly;
			refilter();
		});
		only.w = font.width("Selected only: OFF") + 18;
		Ui.Btn clear = new Ui.Btn(() -> "Clear all", false, () -> {
			sel.selectedItems().clear();
			sel.saveSelection();
			refilter();
		});
		Ui.Btn done = new Ui.Btn(() -> "Done", true, this::onClose);
		btns.add(only);
		btns.add(clear);
		btns.add(done);
		Ui.flow(btns, font, LEFT + 280, 30, width - LEFT, LEFT + 280, 4);

		showSide = width >= 520;
		int bottom = height - 24;
		sw = showSide ? SIDE_W : 0;
		gx = LEFT;
		gy = TOP;
		gw = width - 2 * LEFT - (showSide ? SIDE_W + 8 : 0);
		gh = bottom - TOP;
		sx = width - LEFT - SIDE_W;
		sy = TOP;
		sh = gh;
		cols = Math.max(1, (gw - 8) / CELL);
		rowsVis = Math.max(1, (gh - 8) / CELL);
		sideVis = Math.max(1, (sh - 28) / SIDE_ROW);

		refilter();
	}

	private void refilter() {
		String q = search == null ? "" : search.getValue().toLowerCase().trim();
		filtered.clear();
		for (Item item : ALL) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (selectedOnly && !sel.selectedItems().containsKey(id)) continue;
			if (!ItemCatalog.matches(q, NAMES.get(item), id.getPath())) continue;
			filtered.add(item);
		}
		scrollRow = 0;
	}

	private int totalRows() {
		return (filtered.size() + cols - 1) / cols;
	}

	private double typedPrice() {
		Double typed = PriceParser.parseInput(priceField.getValue());
		return typed != null ? typed : sel.defaultPriceValue();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);

		Ui.text(g, font, sel.selectionTitle(), LEFT, 8, Ui.ACCENT);
		Ui.text(g, font, "Search", LEFT, 20, Ui.MUTED);
		Ui.text(g, font, sel.priceLabel(), LEFT + 180, 20, Ui.MUTED);
		for (Ui.Btn b : btns) b.draw(g, font, mx, my);

		Map<Identifier, Double> picked = sel.selectedItems();

		// Grid
		Ui.card(g, gx, gy, gw, gh);
		Item hovered = null;
		for (int r = 0; r < rowsVis; r++) {
			for (int c = 0; c < cols; c++) {
				int idx = (scrollRow + r) * cols + c;
				if (idx >= filtered.size()) break;
				Item item = filtered.get(idx);
				int x = gx + 4 + c * CELL;
				int y = gy + 4 + r * CELL;
				if (picked.containsKey(BuiltInRegistries.ITEM.getKey(item))) {
					Ui.rect(g, x, y, CELL, CELL, 0x605CE08A);
					Ui.border(g, x, y, CELL, CELL, Ui.GREEN);
				}
				if (Ui.inside(mx, my, x, y, CELL, CELL)) {
					Ui.rect(g, x, y, CELL, CELL, Ui.HOVER);
					hovered = item;
				}
				g.item(item.getDefaultInstance(), x + 2, y + 2);
			}
		}
		if (filtered.isEmpty()) {
			Ui.textCenter(g, font, "No items match", gx + gw / 2, gy + gh / 2 - 4, Ui.MUTED);
		}
		if (totalRows() > rowsVis) {
			int trackH = gh - 8;
			int thumbH = Math.max(14, trackH * rowsVis / totalRows());
			int maxScroll = totalRows() - rowsVis;
			int thumbY = gy + 4 + (trackH - thumbH) * scrollRow / maxScroll;
			Ui.rect(g, gx + gw - 5, gy + 4, 3, trackH, Ui.PANEL_ALT);
			Ui.rect(g, gx + gw - 5, thumbY, 3, thumbH, Ui.ACCENT);
		}

		// Side panel with the picked items
		if (showSide) {
			Ui.card(g, sx, sy, sw, sh);
			Ui.text(g, font, "Selected (" + picked.size() + ")", sx + 8, sy + 8, Ui.TEXT);
			Ui.rect(g, sx + 1, sy + 22, sw - 2, 1, Ui.BORDER);
			List<Map.Entry<Identifier, Double>> list = new ArrayList<>(picked.entrySet());
			int maxSide = Math.max(0, list.size() - sideVis);
			sideScroll = Math.max(0, Math.min(maxSide, sideScroll));
			if (list.isEmpty()) {
				Ui.textCenter(g, font, "Nothing selected yet", sx + sw / 2, sy + 40, Ui.MUTED);
				Ui.textCenter(g, font, "Click items on the left", sx + sw / 2, sy + 52, Ui.MUTED);
			}
			for (int i = 0; i < sideVis; i++) {
				int idx = sideScroll + i;
				if (idx >= list.size()) break;
				Map.Entry<Identifier, Double> e = list.get(idx);
				Item it = BY_ID.get(e.getKey());
				if (it == null) continue;
				int y = sy + 26 + i * SIDE_ROW;
				if (Ui.inside(mx, my, sx + 1, y, sw - 2, SIDE_ROW)) Ui.rect(g, sx + 1, y, sw - 2, SIDE_ROW, Ui.HOVER);
				g.item(it.getDefaultInstance(), sx + 4, y + 2);
				String price = "$" + OrdersUtil.compact(e.getValue());
				int priceW = font.width(price);
				Ui.text(g, font, Ui.trim(font, NAMES.get(it), sw - 32 - priceW - 12), sx + 24, y + 6, Ui.SOFT);
				Ui.textRight(g, font, price, sx + sw - 8, y + 6, Ui.GREEN);
			}
			if (list.size() > sideVis) {
				Ui.textCenter(g, font, "Scroll for more", sx + sw / 2, sy + sh - 11, Ui.MUTED);
			}
		}

		Ui.text(g, font, "Left-click: select / deselect     Right-click: set price (uses the price box)     Click a selected item on the right to remove it",
				LEFT, height - 16, Ui.MUTED);

		if (hovered != null) {
			Double price = picked.get(BuiltInRegistries.ITEM.getKey(hovered));
			String tip = NAMES.get(hovered) + (price == null
					? "  (click to select)"
					: "  (selected, $" + OrdersUtil.money(price) + " each)");
			g.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
		}
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x();
		double my = event.y();
		int button = event.button();
		Map<Identifier, Double> picked = sel.selectedItems();

		if (button == 0) {
			for (Ui.Btn b : btns) {
				if (b.hit(mx, my)) {
					b.action.run();
					return true;
				}
			}
		}

		// Grid
		if (Ui.inside(mx, my, gx + 4, gy + 4, cols * CELL, rowsVis * CELL)) {
			int c = (int) ((mx - gx - 4) / CELL);
			int r = (int) ((my - gy - 4) / CELL);
			int idx = (scrollRow + r) * cols + c;
			if (idx >= 0 && idx < filtered.size()) {
				Identifier id = BuiltInRegistries.ITEM.getKey(filtered.get(idx));
				if (button == 1) {
					if (picked.containsKey(id)) picked.put(id, typedPrice());
				} else if (picked.containsKey(id)) {
					picked.remove(id);
				} else {
					picked.put(id, typedPrice());
				}
				sel.saveSelection();
				if (selectedOnly) refilter();
				return true;
			}
		}

		// Side panel
		if (showSide && Ui.inside(mx, my, sx + 1, sy + 26, sw - 2, sideVis * SIDE_ROW)) {
			int i = (int) ((my - sy - 26) / SIDE_ROW);
			List<Map.Entry<Identifier, Double>> list = new ArrayList<>(picked.entrySet());
			int idx = sideScroll + i;
			if (idx >= 0 && idx < list.size()) {
				Identifier id = list.get(idx).getKey();
				if (button == 1) picked.put(id, typedPrice());
				else picked.remove(id);
				sel.saveSelection();
				if (selectedOnly) refilter();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int step = (int) Math.signum(scrollY);
		if (showSide && mouseX >= sx) {
			sideScroll = Math.max(0, sideScroll - step);
		} else {
			int maxScroll = Math.max(0, totalRows() - rowsVis);
			scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - step));
		}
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
