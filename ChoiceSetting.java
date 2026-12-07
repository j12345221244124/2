package com.donututils.setting;

import com.donututils.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Pick one of several options by clicking to cycle through them. Value = index of the option. */
public class ChoiceSetting extends Setting<Integer> {
	private final String[] options;

	public ChoiceSetting(String name, String[] options, int def) {
		super(name, def);
		this.options = options;
	}

	@Override
	public String display() {
		return options[Math.floorMod(value, options.length)];
	}

	@Override
	public boolean cyclable() {
		return true;
	}

	@Override
	public void cycle() {
		value = (value + 1) % options.length;
		Config.save();
	}

	@Override
	public AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w) {
		return Button.builder(Component.literal(display()), b -> {
			cycle();
			b.setMessage(Component.literal(display()));
		}).bounds(x, y, w, 20).build();
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(display());
	}

	@Override
	public void fromJson(JsonElement e) {
		if (e == null || !e.isJsonPrimitive()) return;
		String s = e.getAsString();
		for (int i = 0; i < options.length; i++) {
			if (options[i].equals(s)) {
				value = i;
				return;
			}
		}
	}
}
