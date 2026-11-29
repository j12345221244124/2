package com.donututils.gui;

import com.donututils.module.Module;
import com.donututils.setting.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Lists every setting of a module: label on the left, widget on the right. */
public class ModuleSettingsScreen extends Screen {
	private static final int LABEL_W = 190;
	private static final int WIDGET_W = 140;

	private final Screen parent;
	private final Module module;
	private final List<String> labels = new ArrayList<>();
	private final List<Integer> ys = new ArrayList<>();

	public ModuleSettingsScreen(Screen parent, Module module) {
		super(Component.literal(module.name));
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
			addRenderableWidget(s.createWidget(minecraft, this, x + LABEL_W, y, WIDGET_W));
			labels.add(s.name);
			ys.add(y);
			y += 24;
		}
		addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
				.bounds(width / 2 - 50, Math.min(height - 28, y + 8), 100, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.text(font, module.name, width / 2 - font.width(module.name) / 2, 20, 0xFFFFFFFF, true);
		int x = (width - (LABEL_W + WIDGET_W)) / 2;
		for (int i = 0; i < labels.size(); i++) {
			graphics.text(font, labels.get(i), x, ys.get(i) + 6, 0xFFFFFFFF, true);
		}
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
