package com.donututils;

import com.donututils.module.Module;
import com.donututils.module.ModuleManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("donututils.json");

	private Config() {}

	public static void save() {
		JsonObject root = new JsonObject();
		for (Module m : ModuleManager.all()) root.add(m.name, m.toJson());
		try {
			Files.writeString(FILE, GSON.toJson(root));
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
			for (Module m : ModuleManager.all()) {
				if (!root.has(m.name) || !root.get(m.name).isJsonObject()) continue;
				try {
					m.fromJson(root.getAsJsonObject(m.name));
				} catch (Exception e) {
					e.printStackTrace(); // one broken module must not wipe the others
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
}
