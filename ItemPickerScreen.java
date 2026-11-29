package com.donututils.gui;

import com.donututils.module.AutoSellModule;
import com.donututils.util.PriceParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Grid of every item in the game. Left-click selects/deselects, right-click on a selected
 * item sets its minimum price to whatever is in the price box.
 */
public class ItemPickerScreen extends Screen {
	private static final int CELL = 20;
	private static final int LEFT = 20;
	private static final int TOP = 70;

	private final Screen parent;
	private final AutoSellModule module;
	private final List<Item> filtered = new ArrayList<>();
	private EditBox search;
	private EditBox priceField;
	private boolean selectedOnly;
	private int scrollRow;

	public ItemPickerScreen(Screen parent, AutoSellModule module) {
		super(Component.literal("Select items to sell"));
		this.parent = parent;
		this.module = module;
	}

	@Override
	protected void init() {
		search = new EditBox(font, LEFT, 30, 160, 20, Component.literal("Search"));
		search.setHint(Component.literal("Search items..."));
		search.setResponder(s -> refilter());
		addRenderableWidget(search);

		priceField = new EditBox(font, LEFT + 175, 30, 90, 20, Component.literal("Price"));
		priceField.setValue(PriceParser.format(module.defaultPrice.get()));
		addRenderableWidget(priceField);

		addRenderableWidget(Button.builder(Component.literal("Selected only: " + (selectedOnly ? "ON" : "OFF")), b -> {
			selectedOnly = !selectedOnly;
			b.setMessage(Component.literal("Selected only: " + (selectedOnly ? "ON" : "OFF")));
			refilter();
		}).bounds(LEFT + 280, 30, 120, 20).build());

		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
				.bounds(width / 2 - 50, height - 28, 100, 20).build());

		refilter();
	}

	private void refilter() {
		String q = search == null ? "" : search.getValue().toLowerCase().trim();
		filtered.clear();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.AIR) continue;
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			if (selectedOnly && !module.items.containsKey(id)) continue;
			if (!q.isEmpty() && !item.getDefaultInstance().getHoverName().getString().toLowerCase().contains(q)
					&& !id.getPath().contains(q)) continue;
			filtered.add(item);
		}
		scrollRow = 0;
	}

	private int cols() {
		return Math.max(1, (width - 2 * LEFT) / CELL);
	}

	private int visibleRows() {
		return Math.max(1, (height - 35 - TOP) / CELL);
	}

	private int totalRows() {
		return (filtered.size() + cols() - 1) / cols();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.text(font, "Search", LEFT, 18, 0xFFAAAAAA, true);
		graphics.text(font, "Min price (each)", LEFT + 175, 18, 0xFFAAAAAA, true);
		graphics.text(font,
				"Selected: " + module.items.size() + "   |   Left-click: select / deselect   |   Right-click: set price of selected item",
				LEFT, 54, 0xFFFFFFFF, true);

		int cols = cols();
		int rows = visibleRows();
		Item hovered = null;
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols; c++) {
				int idx = (scrollRow + r) * cols + c;
				if (idx >= filtered.size()) break;
				Item item = filtered.get(idx);
				int x = LEFT + c * CELL;
				int y = TOP + r * CELL;
				if (module.items.containsKey(BuiltInRegistries.ITEM.getKey(item))) {
					graphics.fill(x, y, x + CELL, y + CELL, 0x9000C000);
				}
				if (mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL) {
					graphics.fill(x, y, x + CELL, y + CELL, 0x40FFFFFF);
					hovered = item;
				}
				graphics.item(item.getDefaultInstance(), x + 2, y + 2);
			}
		}
		if (hovered != null) {
			Double price = module.items.get(BuiltInRegistries.ITEM.getKey(hovered));
			String name = hovered.getDefaultInstance().getHoverName().getString();
			String tip = price == null
					? name + "  (click to select)"
					: name + "  (selected, min $" + PriceParser.format(price) + " each)";
			graphics.setTooltipForNextFrame(font, Component.literal(tip), mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mouseX = event.x();
		double mouseY = event.y();
		if (mouseX < LEFT || mouseY < TOP) return false;
		int c = (int) ((mouseX - LEFT) / CELL);
		int r = (int) ((mouseY - TOP) / CELL);
		if (c >= cols() || r >= visibleRows()) return false;
		int idx = (scrollRow + r) * cols() + c;
		if (idx < 0 || idx >= filtered.size()) return false;

		Identifier id = BuiltInRegistries.ITEM.getKey(filtered.get(idx));
		Double typed = PriceParser.parseInput(priceField.getValue());
		double price = typed != null ? typed : module.defaultPrice.get();

		if (event.button() == 1) {
			if (module.items.containsKey(id)) module.items.put(id, price);
		} else if (module.items.containsKey(id)) {
			module.items.remove(id);
		} else {
			module.items.put(id, price);
		}
		module.saveItems();
		if (selectedOnly) refilter();
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int maxScroll = Math.max(0, totalRows() - visibleRows());
		scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - (int) Math.signum(scrollY)));
		return true;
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
