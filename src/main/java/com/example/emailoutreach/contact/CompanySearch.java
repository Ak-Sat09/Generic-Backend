package com.example.emailoutreach.contact;

import com.example.emailoutreach.contact.ContactStore.CompanyCounts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Company list with status counts: search by name, filter by status, sort.
 * Search uses Atlas Search (partial words and small typos). If Atlas Search fails or finds nothing,
 * for example before the index exists, it matches names here instead, with the same typo tolerance.
 */
@Service
public class CompanySearch {

    private static final Logger log = LoggerFactory.getLogger(CompanySearch.class);
    static final int MAX_RESULTS = 500;

    private final ContactStore store;

    public CompanySearch(ContactStore store) {
        this.store = store;
    }

    /**
     * @param query    company name to look for; blank lists every company
     * @param statuses only companies with at least one contact in any of these statuses; empty means all
     * @param sort     "relevance" (default when searching), "name" (default otherwise), "total", or a status name
     */
    public Result find(String query, Set<String> statuses, String sort) {
        String q = query == null ? "" : query.trim();
        Map<String, Double> scores = null;
        String engine = "none";
        if (!q.isEmpty()) {
            if (q.length() > 100) q = q.substring(0, 100);
            try {
                scores = store.searchCompanyNames(q, MAX_RESULTS);
                engine = "atlas";
            } catch (RuntimeException e) {
                log.warn("Atlas Search not available, using simple search: {}", e.getMessage());
            }
            if (scores == null || scores.isEmpty()) {
                scores = localMatch(q, store.companyNames());
                engine = "simple";
            }
            if (scores.isEmpty()) {
                return new Result(q, engine, List.of());
            }
        }

        Map<String, Double> finalScores = scores;
        List<CompanyCounts> rows = store.companyCounts(scores == null ? null : scores.keySet()).stream()
                .map(c -> finalScores == null ? c
                        : new CompanyCounts(c.companyName(), c.total(), c.statuses(), finalScores.get(c.companyName())))
                .filter(c -> statuses.isEmpty() || statuses.stream().anyMatch(s -> c.count(s) > 0))
                .sorted(order(sort, !q.isEmpty()))
                .limit(MAX_RESULTS)
                .toList();
        return new Result(q, engine, rows);
    }

    static Comparator<CompanyCounts> order(String sort, boolean searching) {
        Comparator<CompanyCounts> byName = Comparator.comparing(CompanyCounts::companyName, String.CASE_INSENSITIVE_ORDER);
        String key = sort == null || sort.isBlank() ? (searching ? "relevance" : "name") : sort.trim();
        return switch (key.toLowerCase(Locale.ROOT)) {
            case "name" -> byName;
            case "total" -> Comparator.comparingLong(CompanyCounts::total).reversed().thenComparing(byName);
            case "relevance" -> Comparator.comparing((CompanyCounts c) -> c.score() == null ? 0 : c.score()).reversed().thenComparing(byName);
            default -> {
                String status = key.toUpperCase(Locale.ROOT);
                yield Comparator.comparingLong((CompanyCounts c) -> c.count(status)).reversed().thenComparing(byName);
            }
        };
    }

    /**
     * Name matching without Atlas: a name matches when it contains the query, or when one of its words
     * (or the start of a word) is within 1 typo of it (2 typos for queries of 5+ letters).
     * Higher score = better match.
     */
    static Map<String, Double> localMatch(String query, List<String> names) {
        String q = query.toLowerCase(Locale.ROOT);
        int allowed = q.length() >= 5 ? 2 : 1;
        Map<String, Double> scores = new HashMap<>();
        for (String name : names) {
            String n = name.toLowerCase(Locale.ROOT);
            double score = 0;
            if (n.equals(q)) score = 100;
            else if (n.startsWith(q)) score = 80;
            else if (n.contains(q)) score = 60;
            else {
                for (String word : n.split("[^\\p{L}\\p{N}]+")) {
                    if (word.isEmpty()) continue;
                    String start = word.length() > q.length() ? word.substring(0, q.length()) : word;
                    int d = Math.min(distance(q, word), distance(q, start));
                    if (d <= allowed && q.length() > d) score = Math.max(score, 40 - 10 * d);
                }
            }
            if (score > 0) scores.put(name, score);
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(MAX_RESULTS)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, java.util.LinkedHashMap::new));
    }

    /** Edit distance, counting a swap of two neighbouring letters as one typo. */
    static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }

    /**
     * @param engine "atlas", "simple" (fallback) or "none" (no search text)
     */
    public record Result(String query, String engine, List<CompanyCounts> companies) {
    }
}
