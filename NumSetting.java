package com.donututils.setting;

import com.donututils.Config;
import com.donututils.util.PriceParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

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
	public String display() {
		return PriceParser.format(value);
	}

	@Override
	public boolean editable() {
		return true;
	}

	@Override
	public boolean applyText(String s) {
		Double d = PriceParser.parseInput(s);
		if (d == null || d < min) return false;
		value = d;
		Config.save();
		return true;
	}

	@Override
	public AbstractWidget createWidget(Minecraft mc, Screen parent, int x, int y, int w) {
		EditBox field = new EditBox(mc.font, x, y, w, 20, Component.literal(name));
		field.setValue(PriceParser.format(value));
		field.setResponder(s -> {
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
