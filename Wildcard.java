package com.tame.banitem;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class Wildcard {

    private Wildcard() {
    }

    static Pattern compile(String pattern) {
        String regex = Arrays.stream(pattern.toUpperCase(Locale.ROOT).split("\\*", -1))
                .map(Pattern::quote)
                .collect(Collectors.joining(".*"));
        return Pattern.compile(regex);
    }

    static boolean matches(String pattern, String name) {
        return compile(pattern).matcher(name.toUpperCase(Locale.ROOT)).matches();
    }
}
