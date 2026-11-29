package com.donututils.setting;

import com.donututils.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class BoolSetting extends Setting<Boolean> {
	public BoolSetting(String name, boolean def) {
		super(name, def);
	}

	private Component label() {
		return Component.literal(value ? "ON" : "OFF");
	}

	@Override
	public AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w) {
		return Button.builder(label(), b -> {
			value = !value;
			b.setMessage(label());
			Config.save();
		}).bounds(x, y, w, 20).build();
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(value);
	}

	@Override
	public void fromJson(JsonElement e) {
		if (e != null && e.isJsonPrimitive()) value = e.getAsBoolean();
	}
}
