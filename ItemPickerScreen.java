package com.donututils.gui;

import com.donututils.module.AutoSellModule;
import com.donututils.util.PriceParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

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
	private TextFieldWidget search;
	private TextFieldWidget priceField;
	private ButtonWidget selectedOnlyButton;
	private boolean selectedOnly;
	private int scrollRow;

	public ItemPickerScreen(Screen parent, AutoSellModule module) {
		super(Text.literal("Select items to sell"));
		this.parent = parent;
		this.module = module;
	}

	@Override
	protected void init() {
		search = new TextFieldWidget(textRenderer, LEFT, 30, 160, 20, Text.literal("Search"));
		search.setPlaceholder(Text.literal("Search items..."));
		search.setChangedListener(s -> refilter());
		addDrawableChild(search);

		priceField = new TextFieldWidget(textRenderer, LEFT + 175, 30, 90, 20, Text.literal("Price"));
		priceField.setText(PriceParser.format(module.defaultPrice.get()));
		addDrawableChild(priceField);

		selectedOnlyButton = ButtonWidget.builder(Text.literal("Selected only: OFF"), b -> {
			selectedOnly = !selectedOnly;
			b.setMessage(Text.literal("Selected only: " + (selectedOnly ? "ON" : "OFF")));
			refilter();
		}).dimensions(LEFT + 280, 30, 120, 20).build();
		addDrawableChild(selectedOnlyButton);

		addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
				.dimensions(width / 2 - 50, height - 28, 100, 20).build());

		refilter();
	}

	private void refilter() {
		String q = search == null ? "" : search.getText().toLowerCase().trim();
		filtered.clear();
		for (Item item : Registries.ITEM) {
			if (item == Items.AIR) continue;
			Identifier id = Registries.ITEM.getId(item);
			if (selectedOnly && !module.items.containsKey(id)) continue;
			if (!q.isEmpty() && !item.getName().getString().toLowerCase().contains(q)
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
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawTextWithShadow(textRenderer, "Search", LEFT, 18, 0xAAAAAA);
		ctx.drawTextWithShadow(textRenderer, "Min price (each)", LEFT + 175, 18, 0xAAAAAA);
		ctx.drawTextWithShadow(textRenderer,
				"Selected: " + module.items.size() + "   |   Left-click: select / deselect   |   Right-click: set price of selected item",
				LEFT, 54, 0xFFFFFF);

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
				if (module.items.containsKey(Registries.ITEM.getId(item))) {
					ctx.fill(x, y, x + CELL, y + CELL, 0x9000C000);
				}
				if (mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL) {
					ctx.fill(x, y, x + CELL, y + CELL, 0x40FFFFFF);
					hovered = item;
				}
				ctx.drawItem(item.getDefaultStack(), x + 2, y + 2);
			}
		}
		if (hovered != null) {
			Double price = module.items.get(Registries.ITEM.getId(hovered));
			List<Text> tip = new ArrayList<>();
			tip.add(hovered.getName());
			tip.add(Text.literal(price == null
					? "§7Click to select"
					: "§aSelected §7- min $" + PriceParser.format(price) + " each"));
			ctx.drawTooltip(textRenderer, tip, mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) return true;
		if (mouseX < LEFT || mouseY < TOP) return false;
		int c = (int) ((mouseX - LEFT) / CELL);
		int r = (int) ((mouseY - TOP) / CELL);
		if (c >= cols() || r >= visibleRows()) return false;
		int idx = (scrollRow + r) * cols() + c;
		if (idx < 0 || idx >= filtered.size()) return false;

		Identifier id = Registries.ITEM.getId(filtered.get(idx));
		Double typed = PriceParser.parseInput(priceField.getText());
		double price = typed != null ? typed : module.defaultPrice.get();

		if (button == 1) {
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
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int maxScroll = Math.max(0, totalRows() - visibleRows());
		scrollRow = Math.max(0, Math.min(maxScroll, scrollRow - (int) Math.signum(verticalAmount)));
		return true;
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
