package com.donututils.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Colors and small drawing helpers shared by all DonutUtils screens. */
public final class Ui {
	public static final int BG = 0xFF14141B;
	public static final int PANEL = 0xFF1B1B25;
	public static final int PANEL_ALT = 0xFF222230;
	public static final int BORDER = 0xFF33334A;
	public static final int ACCENT = 0xFFFF8FB8;
	public static final int TEXT = 0xFFEDEDF4;
	public static final int SOFT = 0xFFC0C0D0;
	public static final int MUTED = 0xFF9494A8;
	public static final int GREEN = 0xFF5CE08A;
	public static final int RED = 0xFFFF6B6B;
	public static final int GOLD = 0xFFFFD166;
	public static final int SILVER = 0xFFD2DAE6;
	public static final int BRONZE = 0xFFE0A070;
	public static final int HOVER = 0x28FFFFFF;
	public static final int OFF = 0xFF3A3A4C;

	public static final int TOGGLE_W = 26;
	public static final int TOGGLE_H = 12;

	private Ui() {}

	public static void rect(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + h, color);
	}

	public static void border(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y, x + 1, y + h, color);
		g.fill(x + w - 1, y, x + w, y + h, color);
	}

	public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		rect(g, x, y, w, h, PANEL);
		border(g, x, y, w, h, BORDER);
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	public static void text(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
		g.text(font, s, x, y, color, true);
	}

	public static void textRight(GuiGraphicsExtractor g, Font font, String s, int rightX, int y, int color) {
		g.text(font, s, rightX - font.width(s), y, color, true);
	}

	public static void textCenter(GuiGraphicsExtractor g, Font font, String s, int centerX, int y, int color) {
		g.text(font, s, centerX - font.width(s) / 2, y, color, true);
	}

	public static String trim(Font font, String s, int maxW) {
		if (maxW <= 0) return "";
		if (font.width(s) <= maxW) return s;
		String ell = "...";
		int end = s.length();
		while (end > 0 && font.width(s.substring(0, end) + ell) > maxW) end--;
		return s.substring(0, end) + ell;
	}

	public static List<String> wrap(Font font, String s, int maxW) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String test = line.length() == 0 ? word : line + " " + word;
			if (font.width(test) > maxW && line.length() > 0) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (line.length() > 0) out.add(line.toString());
		return out;
	}

	/** A small on/off switch. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on) {
		rect(g, x, y, TOGGLE_W, TOGGLE_H, on ? ACCENT : OFF);
		rect(g, on ? x + 15 : x + 1, y + 1, 10, TOGGLE_H - 2, 0xFFFFFFFF);
	}

	public static void button(GuiGraphicsExtractor g, Font font, String label, int x, int y, int w, int h,
			boolean hover, boolean accent, boolean enabled) {
		int bg;
		if (!enabled) bg = 0xFF242430;
		else if (accent) bg = hover ? 0xFFFFA9C9 : ACCENT;
		else bg = hover ? 0xFF38384C : 0xFF2A2A3A;
		rect(g, x, y, w, h, bg);
		if (!accent) border(g, x, y, w, h, enabled && hover ? ACCENT : BORDER);
		int tc = !enabled ? MUTED : accent ? 0xFF1A1A22 : TEXT;
		String t = trim(font, label, w - 8);
		g.text(font, t, x + (w - font.width(t)) / 2, y + (h - 8) / 2, tc, false);
	}

	/** A clickable button used by the custom-drawn screens. */
	public static final class Btn {
		public final Supplier<String> label;
		public final Runnable action;
		public final boolean accent;
		public BooleanSupplier enabled = () -> true;
		public int x, y, w, h = 20;

		public Btn(Supplier<String> label, boolean accent, Runnable action) {
			this.label = label;
			this.accent = accent;
			this.action = action;
		}

		public boolean hit(double mx, double my) {
			return enabled.getAsBoolean() && inside(mx, my, x, y, w, h);
		}

		public void draw(GuiGraphicsExtractor g, Font font, int mx, int my) {
			button(g, font, label.get(), x, y, w, h, inside(mx, my, x, y, w, h), accent, enabled.getAsBoolean());
		}
	}

	/** Places buttons left to right and wraps to a new row when the line is full. Returns the bottom y. */
	public static int flow(List<Btn> btns, Font font, int startX, int startY, int maxX, int wrapX, int gap) {
		int x = startX;
		int y = startY;
		for (Btn b : btns) {
			if (b.w <= 0) b.w = font.width(b.label.get()) + 18;
			if (x + b.w > maxX && x > wrapX) {
				x = wrapX;
				y += 24;
			}
			b.x = x;
			b.y = y;
			x += b.w + gap;
		}
		return y + 20;
	}
}
