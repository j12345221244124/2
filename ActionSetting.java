package com.donututils.setting;

import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

/** A button that runs something (e.g. opens a sub-screen). Not persisted. */
public class ActionSetting extends Setting<Void> {
	private final String buttonLabel;
	private final Consumer<Screen> action;

	public ActionSetting(String name, String buttonLabel, Consumer<Screen> action) {
		super(name, null);
		this.buttonLabel = buttonLabel;
		this.action = action;
	}

	@Override
	public ClickableWidget createWidget(MinecraftClient mc, Screen parent, int x, int y, int w) {
		return ButtonWidget.builder(Text.literal(buttonLabel), b -> action.accept(parent))
				.dimensions(x, y, w, 20).build();
	}
}
