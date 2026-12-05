package com.donututils.module;

import java.util.Map;
import net.minecraft.resources.Identifier;

/** Anything that keeps a list of picked items, each with a price. Used by the item picker. */
public interface ItemSelection {
	Map<Identifier, Double> selectedItems();

	double defaultPriceValue();

	void saveSelection();

	/** Label for the price box, e.g. "Min price (each)". */
	String priceLabel();

	/** Title shown at the top of the picker. */
	String selectionTitle();
}
