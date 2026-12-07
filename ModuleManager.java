package com.donututils.module;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class ModuleManager {
	private static final List<Module> MODULES = new ArrayList<>();
	/** Only one module may drive the /orders menu at a time. */
	private static Module lockOwner;

	private ModuleManager() {}

	public static void init() {
		MODULES.add(new AutoSellModule());
		MODULES.add(new OrderScannerModule(false));
		MODULES.add(new OrderScannerModule(true));
		// Add future modules here.
	}

	public static List<Module> all() {
		return MODULES;
	}

	public static boolean acquire(Module m) {
		if (lockOwner == null || lockOwner == m) {
			lockOwner = m;
			return true;
		}
		return false;
	}

	public static void release(Module m) {
		if (lockOwner == m) lockOwner = null;
	}

	public static void tick(Minecraft mc) {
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
