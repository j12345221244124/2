package com.donututils.setting;

import com.donututils.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public class TextSetting extends Setting<String> {
	public TextSetting(String name, String def) {
		super(name, def);
	}

	@Override
	public ClickableWidget createWidget(MinecraftClient mc, Screen parent, int x, int y, int w) {
		TextFieldWidget field = new TextFieldWidget(mc.textRenderer, x, y, w, 20, Text.literal(name));
		field.setMaxLength(64);
		field.setText(value);
		field.setChangedListener(s -> {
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
