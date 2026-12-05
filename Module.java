package com.donututils.module;

import com.donututils.Config;
import com.donututils.setting.Setting;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

public abstract class Module {
	public final String name;
	public final String description;
	public final List<Setting<?>> settings = new ArrayList<>();
	private boolean enabled;

	protected Module(String name, String description) {
		this.name = name;
		this.description = description;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void toggle() {
		setEnabled(!enabled);
	}

	public void setEnabled(boolean value) {
		if (value == enabled) return;
		enabled = value;
		if (value) onEnable();
		else onDisable();
		Config.save();
	}

	public void onEnable() {}

	public void onDisable() {}

	public void onTick(Minecraft mc) {}

	/** One line shown under the module name in the menu. Null = nothing. */
	public String status() {
		return null;
	}

	/** Hook for modules that persist more than their settings. */
	protected void writeExtra(JsonObject o) {}

	protected void readExtra(JsonObject o) {}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("enabled", enabled);
		JsonObject s = new JsonObject();
		for (Setting<?> st : settings) {
			JsonElement e = st.toJson();
			if (e != null) s.add(st.name, e);
		}
		o.add("settings", s);
		writeExtra(o);
		return o;
	}

	public void fromJson(JsonObject o) {
		if (o.has("enabled")) enabled = o.get("enabled").getAsBoolean();
		if (o.has("settings") && o.get("settings").isJsonObject()) {
			JsonObject s = o.getAsJsonObject("settings");
			for (Setting<?> st : settings) {
				if (s.has(st.name)) st.fromJson(s.get(st.name));
			}
		}
		readExtra(o);
	}
}
