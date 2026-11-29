package com.donututils.setting;

import com.google.gson.JsonElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;

public abstract class Setting<T> {
	public final String name;
	protected T value;

	protected Setting(String name, T value) {
		this.name = name;
		this.value = value;
	}

	public T get() {
		return value;
	}

	public void set(T value) {
		this.value = value;
	}

	/** Builds the widget shown in the module's settings screen. */
	public abstract ClickableWidget createWidget(MinecraftClient mc, Screen parent, int x, int y, int w);

	/** Null means "don't persist". */
	public JsonElement toJson() {
		return null;
	}

	public void fromJson(JsonElement e) {}
}
