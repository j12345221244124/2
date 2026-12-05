package com.donututils.setting;

import com.donututils.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class TextSetting extends Setting<String> {
	public TextSetting(String name, String def) {
		super(name, def);
	}

	@Override
	public String display() {
		return value;
	}

	@Override
	public boolean editable() {
		return true;
	}

	@Override
	public boolean applyText(String s) {
		value = s;
		Config.save();
		return true;
	}

	@Override
	public AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w) {
		EditBox field = new EditBox(mc.font, x, y, w, 20, Component.literal(name));
		field.setMaxLength(64);
		field.setValue(value);
		field.setResponder(s -> {
			value = s;
			Config.save();
		});
		return field;
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(value);
	}

	@Override
	public void fromJson(JsonElement e) {
		if (e != null && e.isJsonPrimitive()) value = e.getAsString();
	}
}
