package com.donututils.util;

import java.util.List;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses prices like "$1,500", "$2.5k", "$3M" out of item lore and user input. */
public final class PriceParser {
	private static final Pattern DOLLAR =
			Pattern.compile("\\$\\s*(\\d[\\d,]*(?:\\.\\d+)?)\\s*([kKmMbB])?(?![a-zA-Z])");
	private static final Pattern PLAIN =
			Pattern.compile("^\\$?\\s*(\\d[\\d,]*(?:\\.\\d+)?)\\s*([kKmMbB])?$");

	private PriceParser() {}

	/** For text fields: "100", "$2.5k", "1m". Returns null if it isn't a number. */
	public static Double parseInput(String s) {
		Matcher m = PLAIN.matcher(s.trim());
		if (!m.matches()) return null;
		return toValue(m.group(1), m.group(2));
	}

	/** Finds the per-item price in a list of lore lines. Prefers lines mentioning "each" or "per". */
	public static OptionalDouble findPrice(List<String> lines) {
		OptionalDouble fallback = OptionalDouble.empty();
		for (String line : lines) {
			Matcher m = DOLLAR.matcher(line);
			if (!m.find()) continue;
			double v = toValue(m.group(1), m.group(2));
			String low = line.toLowerCase();
			if (low.contains("each") || low.contains("per")) return OptionalDouble.of(v);
			if (fallback.isEmpty()) fallback = OptionalDouble.of(v);
		}
		return fallback;
	}

	public static String format(double v) {
		if (v == Math.floor(v) && !Double.isInfinite(v)) return String.valueOf((long) v);
		return String.valueOf(v);
	}

	private static double toValue(String num, String suffix) {
		double v = Double.parseDouble(num.replace(",", ""));
		if (suffix == null) return v;
		return switch (Character.toLowerCase(suffix.charAt(0))) {
			case 'k' -> v * 1_000d;
			case 'm' -> v * 1_000_000d;
			case 'b' -> v * 1_000_000_000d;
			default -> v;
		};
	}
}
