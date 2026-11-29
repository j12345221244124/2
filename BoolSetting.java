package com.donututils.setting;

import com.donututils.Config;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

public class BoolSetting extends Setting<Boolean> {
	public BoolSetting(String name, boolean def) {
		super(name, def);
	}

	private Text label() {
		return Text.literal(value ? "ON" : "OFF");
	}

	@Override
	public ClickableWidget createWidget(MinecraftClient mc, Screen parent, int x, int y, int w) {
		return ButtonWidget.builder(label(), b -> {
			value = !value;
			b.setMessage(label());
			Config.save();
		}).dimensions(x, y, w, 20).build();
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
