package com.donututils.gui;

import com.donututils.DonutUtilsClient;
import com.donututils.module.Module;
import com.donututils.module.ModuleManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** The menu opened with Right Shift. One row per module: toggle button + settings button. */
public class ModuleMenuScreen extends Screen {
	private static final int ROW_W = 220;

	public ModuleMenuScreen() {
		super(Component.literal("DonutUtils"));
	}

	private static Component label(Module m) {
		return Component.literal(m.name + ": " + (m.isEnabled() ? "§aON" : "§cOFF"));
	}

	@Override
	protected void init() {
		int x = (width - ROW_W) / 2;
		int y = 60;
		for (Module m : ModuleManager.all()) {
			addRenderableWidget(Button.builder(label(m), b -> {
				m.toggle();
				b.setMessage(label(m));
			}).bounds(x, y, ROW_W - 24, 20).tooltip(Tooltip.create(Component.literal(m.description))).build());
			addRenderableWidget(Button.builder(Component.literal("..."),
					b -> minecraft.gui.setScreen(new ModuleSettingsScreen(this, m)))
					.bounds(x + ROW_W - 20, y, 20, 20).tooltip(Tooltip.create(Component.literal("Settings"))).build());
			y += 24;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		center(graphics, "DonutUtils", 40, 0xFFFFFFFF);
		center(graphics, "Click to toggle  |  ... = settings  |  Right Shift = close",
				62 + ModuleManager.all().size() * 24, 0xFFAAAAAA);
	}

	private void center(GuiGraphicsExtractor graphics, String text, int y, int color) {
		graphics.text(font, text, width / 2 - font.width(text) / 2, y, color, true);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (DonutUtilsClient.menuKey.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
