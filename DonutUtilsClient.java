package com.donututils;

import com.donututils.gui.ModuleMenuScreen;
import com.donututils.module.ModuleManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class DonutUtilsClient implements ClientModInitializer {
	public static KeyBinding menuKey;

	@Override
	public void onInitializeClient() {
		ModuleManager.init();
		Config.load();

		menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.donututils.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, "category.donututils"));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.wasPressed()) {
				if (mc.currentScreen == null) mc.setScreen(new ModuleMenuScreen());
			}
			ModuleManager.tick(mc);
		});
	}
}
