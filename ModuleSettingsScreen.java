package com.donututils.gui;

import com.donututils.module.Module;
import com.donututils.setting.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Lists every setting of a module: label on the left, widget on the right. */
public class ModuleSettingsScreen extends Screen {
	private static final int LABEL_W = 190;
	private static final int WIDGET_W = 140;

	private final Screen parent;
	private final Module module;
	private final List<String> labels = new ArrayList<>();
	private final List<Integer> ys = new ArrayList<>();

	public ModuleSettingsScreen(Screen parent, Module module) {
		super(Text.literal(module.name));
		this.parent = parent;
		this.module = module;
	}

	@Override
	protected void init() {
		labels.clear();
		ys.clear();
		int x = (width - (LABEL_W + WIDGET_W)) / 2;
		int y = 45;
		for (Setting<?> s : module.settings) {
			addDrawableChild(s.createWidget(client, this, x + LABEL_W, y, WIDGET_W));
			labels.add(s.name);
			ys.add(y);
			y += 24;
		}
		addDrawableChild(ButtonWidget.builder(Text.literal("Back"), b -> close())
				.dimensions(width / 2 - 50, Math.min(height - 28, y + 8), 100, 20).build());
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(module.name), width / 2, 20, 0xFFFFFF);
		int x = (width - (LABEL_W + WIDGET_W)) / 2;
		for (int i = 0; i < labels.size(); i++) {
			ctx.drawTextWithShadow(textRenderer, labels.get(i), x, ys.get(i) + 6, 0xFFFFFF);
		}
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
