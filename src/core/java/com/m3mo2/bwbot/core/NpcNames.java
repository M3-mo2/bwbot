package com.m3mo2.bwbot.core;

import java.util.Locale;

/** Whole-word NPC name detection so players such as "npcslayer" or "shopkeeper1" are never mistaken for NPCs. */
public final class NpcNames {
    private static final String[] WORDS = {"shop", "merchant", "npc", "keeper", "villager"};

    private NpcNames() {
    }

    public static boolean isNpc(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                word.append(c);
            } else {
                if (isNpcWord(word)) return true;
                word.setLength(0);
            }
        }
        return isNpcWord(word);
    }

    private static boolean isNpcWord(StringBuilder word) {
        if (word.length() == 0) return false;
        String token = word.toString();
        for (int i = 0; i < WORDS.length; i++) {
            if (token.equals(WORDS[i])) return true;
        }
        return false;
    }
}
