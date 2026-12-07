package com.donututils.setting;

import com.google.gson.JsonElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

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

	/** Builds a vanilla widget for this setting (used by the old settings screen). */
	public abstract AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w);

	/** Text shown in the menu for this setting's value. */
	public String display() {
		return String.valueOf(value);
	}

	/** True if clicking the value in the menu should open the text editor. */
	public boolean editable() {
		return false;
	}

	/** True if clicking the value in the menu should switch to the next option. */
	public boolean cyclable() {
		return false;
	}

	public void cycle() {}

	/** Applies text typed in the editor. Returns false if the text isn't valid. */
	public boolean applyText(String s) {
		return false;
	}

	/** Null means "don't persist". */
	public JsonElement toJson() {
		return null;
	}

	public void fromJson(JsonElement e) {}
}
