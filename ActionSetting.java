package com.donututils.setting;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A button that runs something (e.g. opens a sub-screen). Not persisted. */
public class ActionSetting extends Setting<Void> {
	private final String buttonLabel;
	private final Consumer<Screen> action;

	public ActionSetting(String name, String buttonLabel, Consumer<Screen> action) {
		super(name, null);
		this.buttonLabel = buttonLabel;
		this.action = action;
	}

	public String label() {
		return buttonLabel;
	}

	public void run(Screen parent) {
		action.accept(parent);
	}

	@Override
	public String display() {
		return buttonLabel;
	}

	@Override
	public AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w) {
		return Button.builder(Component.literal(buttonLabel), b -> action.accept(parent))
				.bounds(x, y, w, 20).build();
	}
}
