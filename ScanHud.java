package com.donututils.gui;

import com.donututils.module.Module;
import com.donututils.module.ModuleManager;
import com.donututils.module.OrderScannerModule;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** Top-left "done/total" counter while Order Prices or Auction Prices is searching. */
public final class ScanHud {
	private ScanHud() {}

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("donututils", "scan_progress"), ScanHud::draw);
	}

	private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		int y = 4;
		for (Module m : ModuleManager.all()) {
			if (!(m instanceof OrderScannerModule s)) continue;
			String p = s.progress();
			if (p == null) continue;
			String label = s.name + "  ";
			int w = mc.font.width(label) + mc.font.width(p) + 8;
			Ui.rect(g, 2, y - 2, w, 13, 0x90000000);
			Ui.text(g, mc.font, label, 6, y, Ui.MUTED);
			Ui.text(g, mc.font, p, 6 + mc.font.width(label), y, Ui.ACCENT);
			y += 15;
		}
	}
}
