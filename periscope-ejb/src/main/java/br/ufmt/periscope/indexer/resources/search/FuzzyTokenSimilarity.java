/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package br.ufmt.periscope.indexer.resources.search;

import java.util.ArrayList;
import java.util.Arrays;

/**
 *
 * @author mattyws
 */
public class FuzzyTokenSimilarity {

    private DamerauLevenshteinAlgorithm dla = new DamerauLevenshteinAlgorithm(1, 1, 1, 1);
    float intersec = 0.0f;
    int t1Size = 1, t2Size = 1;
    float editThreshold, tokenThreshold, dice, cosine, jaccard;

    /**
     * 
     * @param tokenThreshold the threshold for token similarity search, must be between [0..1]
     * @param editThreshold  the threshold for demerau levenshtein distance, must be between [0..1]
     */
    public FuzzyTokenSimilarity(float tokenThreshold, float editThreshold) {
        this.editThreshold = editThreshold;
        this.tokenThreshold = tokenThreshold;
    }

    public float execute(String s1, String s2) {
        if (s1 == null || s2 == null || s1.isBlank() || s2.isBlank()) {
            intersec = 0.0f;
            dice = 0.0f;
            cosine = 0.0f;
            jaccard = 0.0f;
            return 0.0f;
        }
        String[] t1 = Arrays.stream(s1.split("_")).filter(t -> !t.isEmpty()).toArray(String[]::new);
        String[] t2 = Arrays.stream(s2.split("_")).filter(t -> !t.isEmpty()).toArray(String[]::new);
        t1Size = t1.length;
        t2Size = t2.length;
        if (t1Size == 0 || t2Size == 0) {
            intersec = 0.0f;
            dice = 0.0f;
            cosine = 0.0f;
            jaccard = 0.0f;
            return 0.0f;
        }
        // Match tokens one-to-one (greedy descending by edit similarity >= editThreshold)
        java.util.List<int[]> indices = new ArrayList<>();
        java.util.List<Float> scores = new ArrayList<>();
        for (int i = 0; i < t1Size; i++) {
            for (int j = 0; j < t2Size; j++) {
                int maxLen = Math.max(t1[i].length(), t2[j].length());
                float sim = 1.0f - (dla.execute(t1[i], t2[j]) * 1.0f / maxLen);
                if (sim >= editThreshold) {
                    indices.add(new int[]{i, j});
                    scores.add(sim);
                }
            }
        }
        Integer[] order = new Integer[scores.size()];
        for (int k = 0; k < order.length; k++) {
            order[k] = k;
        }
        Arrays.sort(order, (a, b) -> Float.compare(scores.get(b), scores.get(a)));
        boolean[] used1 = new boolean[t1Size];
        boolean[] used2 = new boolean[t2Size];
        intersec = 0.0f;
        for (int idx : order) {
            int[] pair = indices.get(idx);
            if (!used1[pair[0]] && !used2[pair[1]]) {
                used1[pair[0]] = true;
                used2[pair[1]] = true;
                intersec += scores.get(idx);
            }
        }
        if (intersec < (tokenThreshold / (2 - tokenThreshold)) * t1Size) {
            intersec = 0.0f;
        }
        // Dice token similarity
        dice = (2 * intersec) / (t1Size + t2Size);
        // Cossine token similarity
        cosine = (float) (intersec / Math.sqrt((double) t1Size * t2Size));
        // Jaccard token similarity
        float denom = t1Size + t2Size - intersec;
        jaccard = denom > 0f ? intersec / denom : 0.0f;
        return intersec;
    }

    public float fuzzyDice() {
        if(dice <= tokenThreshold)
            return 0;
        return dice;
    }

    public float fuzzyCosine() {
        if(cosine <= tokenThreshold) 
            return 0;
        return cosine;
    }

    public float fuzzyJaccard() {
        if(jaccard <= tokenThreshold)
            return 0;
        return jaccard;
    }

    public float getDice() {
        return dice;
    }    

    public float getCosine() {
        return cosine;
    }

    public float getJaccard() {
        return jaccard;
    }
}
