package com.donututils.module;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;

public final class ModuleManager {
	private static final List<Module> MODULES = new ArrayList<>();

	private ModuleManager() {}

	public static void init() {
		MODULES.add(new AutoSellModule());
		// Add future modules here.
	}

	public static List<Module> all() {
		return MODULES;
	}

	public static void tick(MinecraftClient mc) {
		for (Module m : MODULES) {
			if (!m.isEnabled()) continue;
			try {
				m.onTick(mc);
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
	}
}
