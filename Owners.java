package com.tame.banitem;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

final class Owners {

    record Claim<E extends Enum<E>>(EnumSet<E> named, EnumSet<E> broad) {
    }

    interface Clash<E extends Enum<E>> {
        void report(E constant, int loser, int winner);
    }

    private Owners() {
    }

    static <E extends Enum<E>> int[] resolve(Class<E> type, List<Claim<E>> claims, Clash<E> clash) {
        int[] owner = new int[type.getEnumConstants().length];
        Arrays.fill(owner, -1);
        for (int index = 0; index < claims.size(); index++) {
            for (E constant : claims.get(index).named()) {
                int current = owner[constant.ordinal()];
                if (current >= 0) {
                    clash.report(constant, index, current);
                } else {
                    owner[constant.ordinal()] = index;
                }
            }
        }
        for (int index = 0; index < claims.size(); index++) {
            for (E constant : claims.get(index).broad()) {
                if (owner[constant.ordinal()] < 0) {
                    owner[constant.ordinal()] = index;
                }
            }
        }
        return owner;
    }
}
