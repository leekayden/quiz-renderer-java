package com.kayde.quizrenderer.core.quiz;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic question shuffling — an exact port of lib/quiz-shuffle.ts
 * (FNV-1a 32-bit hash + mulberry32). Java int arithmetic naturally provides
 * the wrapping 32-bit semantics of Math.imul, so a given seed produces the
 * identical permutation to the web app. Review screens rely on this.
 */
public final class Shuffle {

    private Shuffle() {}

    static int fnv1a(String str) {
        int h = (int) 2166136261L;
        for (int i = 0; i < str.length(); i++) {
            h ^= str.charAt(i);
            h *= 16777619;
        }
        return h;
    }

    /** mulberry32 seeded PRNG returning [0, 1). */
    static double mulberry32Next(int[] state) {
        state[0] = state[0] + 0x6d2b79f5;
        int t = state[0];
        t = (t ^ (t >>> 15)) * (t | 1);
        t ^= t + ((t ^ (t >>> 7)) * (t | 61));
        // JS does `>>> 0` before dividing; Java ints stay signed, so mask to uint32.
        return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
    }

    public static <T> List<T> shuffleQuestions(List<T> questions, String seed) {
        if (questions == null || questions.size() < 2) return new ArrayList<>(questions);
        int[] state = {fnv1a(seed)};
        List<T> arr = new ArrayList<>(questions);
        for (int i = arr.size() - 1; i > 0; i--) {
            int j = (int) Math.floor(mulberry32Next(state) * (i + 1));
            T tmp = arr.get(i);
            arr.set(i, arr.get(j));
            arr.set(j, tmp);
        }
        return arr;
    }
}
