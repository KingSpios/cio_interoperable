package com.alex.test.client;

import java.util.List;

/** Compile-only signature stub (never packaged): the villager skin sets. */
public enum VillagerTheme {
    CLASSIC, LONDON, MODERN, RUSTIC;

    public static VillagerTheme current() {
        throw new AssertionError("stub");
    }

    public static void refresh() {
        throw new AssertionError("stub");
    }

    public static List<String> withChange(List<? extends String> lines, VillagerTheme inUse, String skin, VillagerTheme from) {
        throw new AssertionError("stub");
    }

    public static List<String> withoutChanges(List<? extends String> lines, VillagerTheme inUse) {
        throw new AssertionError("stub");
    }
}
