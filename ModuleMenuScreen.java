package com.donututils.gui;

import com.donututils.module.Module;
import com.donututils.module.ModuleManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** The menu opened with Right Shift. One row per module: toggle button + settings button. */
public class ModuleMenuScreen extends Screen {
	private static final int ROW_W = 220;

	public ModuleMenuScreen() {
		super(Text.literal("DonutUtils"));
	}

	private static Text label(Module m) {
		return Text.literal(m.name + ": " + (m.isEnabled() ? "§aON" : "§cOFF"));
	}

	@Override
	protected void init() {
		int x = (width - ROW_W) / 2;
		int y = 60;
		for (Module m : ModuleManager.all()) {
			addDrawableChild(ButtonWidget.builder(label(m), b -> {
				m.toggle();
				b.setMessage(label(m));
			}).dimensions(x, y, ROW_W - 24, 20).tooltip(Tooltip.of(Text.literal(m.description))).build());
			addDrawableChild(ButtonWidget.builder(Text.literal("..."),
					b -> client.setScreen(new ModuleSettingsScreen(this, m)))
					.dimensions(x + ROW_W - 20, y, 20, 20).tooltip(Tooltip.of(Text.literal("Settings"))).build());
			y += 24;
		}
	}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		int x = (width - ROW_W) / 2 - 10;
		ctx.fill(x, 30, x + ROW_W + 20, 60 + ModuleManager.all().size() * 24 + 24, 0xCC101010);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("DonutUtils"), width / 2, 40, 0xFFFFFF);
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("Click to toggle  |  ... = settings  |  Right Shift = close"),
				width / 2, 62 + ModuleManager.all().size() * 24, 0xAAAAAA);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
