package com.donututils.setting;

import com.donututils.Config;
import com.donututils.util.PriceParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** A number typed into a text field. Accepts "1500", "$2.5k", "3m". */
public class NumSetting extends Setting<Double> {
	private final double min;

	public NumSetting(String name, double def, double min) {
		super(name, def);
		this.min = min;
	}

	public int asInt() {
		return (int) Math.round(value);
	}

	@Override
	public ClickableWidget createWidget(MinecraftClient mc, Screen parent, int x, int y, int w) {
		TextFieldWidget field = new TextFieldWidget(mc.textRenderer, x, y, w, 20, Text.literal(name));
		field.setText(PriceParser.format(value));
		field.setChangedListener(s -> {
			Double d = PriceParser.parseInput(s);
			if (d != null && d >= min) {
				value = d;
				Config.save();
			}
		});
		return field;
	}

	@Override
	public JsonElement toJson() {
		return new JsonPrimitive(value);
	}

	@Override
	public void fromJson(JsonElement e) {
		if (e != null && e.isJsonPrimitive()) value = e.getAsDouble();
	}
}
