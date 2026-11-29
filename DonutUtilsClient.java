package com.donututils;

import com.donututils.gui.ModuleMenuScreen;
import com.donututils.module.ModuleManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DonutUtilsClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("donututils");
	public static KeyBinding menuKey;
	private static boolean rightShiftWasDown;

	@Override
	public void onInitializeClient() {
		ModuleManager.init();
		Config.load();

		menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.donututils.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, "category.donututils"));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			boolean open = false;

			// Normal keybinding (rebindable in Controls).
			while (menuKey.wasPressed()) open = true;

			// Fallback: watch Right Shift directly so the menu opens even if the keybinding misbehaves.
			boolean down = InputUtil.isKeyPressed(mc.getWindow().getHandle(), GLFW.GLFW_KEY_RIGHT_SHIFT);
			if (down && !rightShiftWasDown) open = true;
			rightShiftWasDown = down;

			if (open && mc.currentScreen == null) mc.setScreen(new ModuleMenuScreen());
			ModuleManager.tick(mc);
		});

		LOG.info("[DonutUtils] loaded - press Right Shift in a world to open the menu");
	}
}
