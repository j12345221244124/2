package com.donututils.gui;

import com.donututils.Config;
import com.donututils.DonutUtilsClient;
import com.donututils.module.Module;
import com.donututils.module.ModuleManager;
import com.donututils.setting.ActionSetting;
import com.donututils.setting.BoolSetting;
import com.donututils.setting.Setting;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The menu opened with Right Shift: module list on the left, the selected module's
 * switch, status and settings on the right. Everything is drawn by hand.
 */
public class ModuleMenuScreen extends Screen {
	private static final int SIDEBAR_W = 160;
	private static final int TITLE_H = 28;
	private static final int SIDE_ROW = 24;
	private static final int ROW_H = 26;
	private static final int PAD = 14;
	private static final int CTRL_W = 140;

	// Remembered between openings.
	private static int selected = 0;
	private static int scroll = 0;

	private int wx, wy, ww, wh;
	private int contentX, contentW, listTop, listBottom, visibleRows;

	public ModuleMenuScreen() {
		super(Component.literal("DonutUtils"));
	}

	private Module module() {
		List<Module> all = ModuleManager.all();
		if (selected >= all.size()) selected = 0;
		return all.get(selected);
	}

	@Override
	protected void init() {
		ww = Math.min(width - 24, 540);
		wh = Math.min(height - 24, 350);
		wx = (width - ww) / 2;
		wy = (height - wh) / 2;
		contentX = wx + SIDEBAR_W + PAD;
		contentW = ww - SIDEBAR_W - 2 * PAD;
		listTop = wy + TITLE_H + 78;
		listBottom = wy + wh - 26;
		visibleRows = Math.max(1, (listBottom - listTop) / ROW_H);
		clampScroll();
	}

	private void clampScroll() {
		int max = Math.max(0, module().settings.size() - visibleRows);
		scroll = Math.max(0, Math.min(max, scroll));
	}

	private int sideRowY(int i) {
		return wy + TITLE_H + 24 + i * SIDE_ROW;
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);

		// Window
		Ui.rect(g, wx - 1, wy - 1, ww + 2, wh + 2, Ui.BORDER);
		Ui.rect(g, wx, wy, ww, wh, Ui.BG);

		// Title bar
		Ui.rect(g, wx, wy, ww, TITLE_H, Ui.PANEL);
		Ui.rect(g, wx, wy + TITLE_H - 1, ww, 1, Ui.ACCENT);
		Ui.text(g, font, "DonutUtils", wx + 12, wy + 10, Ui.ACCENT);
		Ui.text(g, font, "v1.0", wx + 18 + font.width("DonutUtils"), wy + 10, Ui.MUTED);
		Ui.textRight(g, font, "Right Shift to close", wx + ww - 12, wy + 10, Ui.MUTED);

		drawSidebar(g, mx, my);
		drawContent(g, mx, my);
	}

	private void drawSidebar(GuiGraphicsExtractor g, int mx, int my) {
		Ui.rect(g, wx, wy + TITLE_H, SIDEBAR_W, wh - TITLE_H, Ui.PANEL);
		Ui.rect(g, wx + SIDEBAR_W - 1, wy + TITLE_H, 1, wh - TITLE_H, Ui.BORDER);
		Ui.text(g, font, "MODULES", wx + 12, wy + TITLE_H + 9, Ui.MUTED);

		List<Module> mods = ModuleManager.all();
		for (int i = 0; i < mods.size(); i++) {
			int y = sideRowY(i);
			if (y + SIDE_ROW > wy + wh - 4) break;
			Module m = mods.get(i);
			boolean sel = i == selected;
			boolean hover = Ui.inside(mx, my, wx, y, SIDEBAR_W - 1, SIDE_ROW);
			if (sel) {
				Ui.rect(g, wx, y, SIDEBAR_W - 1, SIDE_ROW, Ui.PANEL_ALT);
				Ui.rect(g, wx, y, 3, SIDE_ROW, Ui.ACCENT);
			} else if (hover) {
				Ui.rect(g, wx, y, SIDEBAR_W - 1, SIDE_ROW, Ui.HOVER);
			}
			String nm = Ui.trim(font, m.name, SIDEBAR_W - 12 - Ui.TOGGLE_W - 14);
			Ui.text(g, font, nm, wx + 12, y + 8, sel ? Ui.TEXT : Ui.SOFT);
			Ui.toggle(g, wx + SIDEBAR_W - 12 - Ui.TOGGLE_W, y + 6, m.isEnabled());
		}
	}

	private void drawContent(GuiGraphicsExtractor g, int mx, int my) {
		Module m = module();
		int y0 = wy + TITLE_H + 12;

		// Header: name + master switch
		Ui.text(g, font, Ui.trim(font, m.name, contentW - 70), contentX, y0, Ui.ACCENT);
		int swX = contentX + contentW - Ui.TOGGLE_W;
		Ui.toggle(g, swX, y0 - 2, m.isEnabled());
		Ui.textRight(g, font, m.isEnabled() ? "ON" : "OFF", swX - 6, y0, m.isEnabled() ? Ui.GREEN : Ui.RED);

		String status = m.status();
		if (status != null) Ui.text(g, font, Ui.trim(font, status, contentW), contentX, y0 + 15, Ui.MUTED);

		List<String> lines = Ui.wrap(font, m.description, contentW);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			Ui.text(g, font, lines.get(i), contentX, y0 + 31 + i * 11, Ui.SOFT);
		}
		Ui.rect(g, contentX - 2, listTop - 8, contentW + 4, 1, Ui.BORDER);

		// Settings
		List<Setting<?>> ss = m.settings;
		for (int r = 0; r < visibleRows; r++) {
			int idx = scroll + r;
			if (idx >= ss.size()) break;
			Setting<?> s = ss.get(idx);
			int y = listTop + r * ROW_H;
			if (r % 2 == 0) Ui.rect(g, contentX - 6, y, contentW + 12, ROW_H, 0x10FFFFFF);
			Ui.text(g, font, Ui.trim(font, s.name, contentW - CTRL_W - 12), contentX, y + 9, Ui.TEXT);
			drawControl(g, s, contentX + contentW - CTRL_W, y, mx, my);
		}

		// Scroll bar + footer
		if (ss.size() > visibleRows) {
			int trackX = wx + ww - 6;
			int trackH = listBottom - listTop;
			Ui.rect(g, trackX, listTop, 3, trackH, Ui.PANEL);
			int thumbH = Math.max(14, trackH * visibleRows / ss.size());
			int maxScroll = ss.size() - visibleRows;
			int thumbY = listTop + (trackH - thumbH) * scroll / maxScroll;
			Ui.rect(g, trackX, thumbY, 3, thumbH, Ui.ACCENT);
			Ui.text(g, font, "Scroll for more settings", contentX, wy + wh - 18, Ui.MUTED);
		} else {
			Ui.text(g, font, "Settings save automatically", contentX, wy + wh - 18, Ui.MUTED);
		}
	}

	private void drawControl(GuiGraphicsExtractor g, Setting<?> s, int cx, int rowY, int mx, int my) {
		int y = rowY + 3;
		if (s instanceof BoolSetting b) {
			Ui.toggle(g, cx + CTRL_W - Ui.TOGGLE_W, rowY + 7, b.get());
		} else if (s instanceof ActionSetting a) {
			Ui.button(g, font, a.label(), cx, y, CTRL_W, 20, Ui.inside(mx, my, cx, y, CTRL_W, 20), true, true);
		} else if (s.editable() || s.cyclable()) {
			boolean hover = Ui.inside(mx, my, cx, y, CTRL_W, 20);
			Ui.rect(g, cx, y, CTRL_W, 20, 0xFF10101A);
			Ui.border(g, cx, y, CTRL_W, 20, hover ? Ui.ACCENT : Ui.BORDER);
			Ui.text(g, font, Ui.trim(font, s.display(), CTRL_W - 12), cx + 6, y + 6, Ui.TEXT);
		}
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		double mx = event.x();
		double my = event.y();
		int button = event.button();

		// Sidebar: click = select, click the switch (or right-click) = toggle
		List<Module> mods = ModuleManager.all();
		for (int i = 0; i < mods.size(); i++) {
			int y = sideRowY(i);
			if (y + SIDE_ROW > wy + wh - 4) break;
			if (!Ui.inside(mx, my, wx, y, SIDEBAR_W - 1, SIDE_ROW)) continue;
			boolean onSwitch = Ui.inside(mx, my, wx + SIDEBAR_W - 12 - Ui.TOGGLE_W - 4, y + 2, Ui.TOGGLE_W + 8, SIDE_ROW - 4);
			if (onSwitch || button == 1) {
				mods.get(i).toggle();
			} else if (i != selected) {
				selected = i;
				scroll = 0;
				clampScroll();
			}
			return true;
		}

		Module m = module();

		// Header switch
		int swX = contentX + contentW - Ui.TOGGLE_W;
		int y0 = wy + TITLE_H + 12;
		if (Ui.inside(mx, my, swX - 50, y0 - 4, Ui.TOGGLE_W + 50, 18)) {
			m.toggle();
			return true;
		}

		// Settings rows
		List<Setting<?>> ss = m.settings;
		for (int r = 0; r < visibleRows; r++) {
			int idx = scroll + r;
			if (idx >= ss.size()) break;
			Setting<?> s = ss.get(idx);
			int rowY = listTop + r * ROW_H;
			int cx = contentX + contentW - CTRL_W;
			int y = rowY + 3;
			if (s instanceof BoolSetting b) {
				if (Ui.inside(mx, my, contentX - 6, rowY, contentW + 12, ROW_H)) {
					b.set(!b.get());
					Config.save();
					return true;
				}
			} else if (s instanceof ActionSetting a) {
				if (Ui.inside(mx, my, cx, y, CTRL_W, 20)) {
					a.run(this);
					return true;
				}
			} else if (s.cyclable()) {
				if (Ui.inside(mx, my, cx, y, CTRL_W, 20)) {
					s.cycle();
					return true;
				}
			} else if (s.editable()) {
				if (Ui.inside(mx, my, cx, y, CTRL_W, 20)) {
					minecraft.gui.setScreen(new EditValueScreen(this, s));
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mouseX >= wx + SIDEBAR_W) {
			scroll -= (int) Math.signum(scrollY);
			clampScroll();
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = getFocused() instanceof EditBox;
		if (!typing && DonutUtilsClient.menuKey.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
