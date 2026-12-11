package com.tame.banitem;

final class Slots {

    static final int ARMOR_START = 36;
    static final int ARMOR_END = 40;
    static final int[] TRIM_ORDER = buildTrimOrder();

    private Slots() {
    }

    static int armorBit(int slot) {
        return slot >= ARMOR_START && slot < ARMOR_END ? 1 << (slot - ARMOR_START) : 0;
    }


    private static int[] buildTrimOrder() {
        int[] order = new int[41];
        int position = 0;
        for (int slot = 35; slot >= 0; slot--) {
            order[position++] = slot;
        }
        order[position++] = 40;
        for (int slot = ARMOR_END - 1; slot >= ARMOR_START; slot--) {
            order[position++] = slot;
        }
        return order;
    }
}
