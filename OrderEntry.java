package com.donututils.module;

import net.minecraft.world.item.Item;

/** One order seen in the /orders menu. */
public record OrderEntry(Item item, String name, double price, int page, int slot) {}
