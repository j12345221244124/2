package com.donututils.gui;

import com.donututils.setting.NumSetting;
import com.donututils.setting.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Small popup for typing a number or text into a setting. */
public class EditValueScreen extends Screen {
	private final Screen parent;
	private final Setting<?> setting;
	private EditBox box;
	private boolean invalid;

	public EditValueScreen(Screen parent, Setting<?> setting) {
		super(Component.literal("Edit value"));
		this.parent = parent;
		this.setting = setting;
	}

	@Override
	protected void init() {
		int cx = width / 2;
		int cy = height / 2;
		box = new EditBox(font, cx - 130, cy - 10, 260, 20, Component.literal(setting.name));
		box.setMaxLength(64);
		box.setValue(setting.display());
		addRenderableWidget(box);
		setFocused(box);

		addRenderableWidget(Button.builder(Component.literal("Save"), b -> save())
				.bounds(cx - 130, cy + 20, 127, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
				.bounds(cx + 3, cy + 20, 127, 20).build());
	}

	private void save() {
		if (setting.applyText(box.getValue())) {
			minecraft.gui.setScreen(parent);
		} else {
			invalid = true;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		int cx = width / 2;
		int cy = height / 2;
		Ui.textCenter(g, font, setting.name, cx, cy - 36, Ui.ACCENT);
		if (setting instanceof NumSetting) {
			Ui.textCenter(g, font, "You can type 1500, $2.5k or 3m", cx, cy - 24, Ui.MUTED);
		}
		if (invalid) {
			Ui.textCenter(g, font, "That value isn't valid", cx, cy + 46, Ui.RED);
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
