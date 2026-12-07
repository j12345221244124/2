package com.donututils;

import com.donututils.gui.ModuleMenuScreen;
import com.donututils.gui.ScanHud;
import com.donututils.module.ModuleManager;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DonutUtilsClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("donututils");
	public static KeyMapping menuKey;

	@Override
	public void onInitializeClient() {
		ModuleManager.init();
		Config.load();

		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("donututils", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.donututils.menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.consumeClick()) {
				if (mc.gui.screen() == null) mc.gui.setScreen(new ModuleMenuScreen());
			}
			ModuleManager.tick(mc);
		});

		ScanHud.register();

		LOG.info("[DonutUtils] loaded - press Right Shift in a world to open the menu");
	}
}
