package com.pharmachain.ai;

import org.springframework.ai.tool.execution.ToolCallResultConverter;
import org.springframework.ai.util.json.JsonParser;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a tool result into JSON for the model, but never longer than a fixed character budget.
 *
 * Why: every tool round re-sends the whole conversation to the LLM, and Groq's free tier allows
 * only about 8,000 tokens per minute. One unfiltered result (hundreds of batches) would make the
 * request fail with HTTP 413/429. When the JSON is too long, the largest list in the result is
 * halved repeatedly and a note tells the model the data was shortened, so it can ask again with
 * filters instead of guessing.
 *
 * The budget defaults to 4000 characters (~1,100 tokens) and can be raised with the environment
 * variable COPILOT_TOOL_RESULT_MAX_CHARS on paid tiers.
 */
public class CompactResultConverter implements ToolCallResultConverter {

    static final int MAX_CHARS = readBudget();

    private static final String NOTE = "Result shortened to fit the AI token budget. Say how many rows exist if "
            + "known and suggest a narrower question (filters, limit) for the rest.";

    @Override
    public String convert(Object result, Type returnType) {
        if (result == null) {
            return "\"No data\"";
        }
        return fit(result, MAX_CHARS);
    }

    static String fit(Object result, int maxChars) {
        Map<String, Object> root = new LinkedHashMap<>();
        if (result instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                root.put(String.valueOf(e.getKey()), copy(e.getValue()));
            }
        } else if (result instanceof List<?> list) {
            root.put("rowCount", list.size());
            root.put("rows", copy(list));
        } else {
            String json = JsonParser.toJson(result);
            return json.length() <= maxChars ? json : JsonParser.toJson(json.substring(0, maxChars) + "...");
        }
        String json = JsonParser.toJson(root);
        int guard = 0;
        while (json.length() > maxChars && guard++ < 40) {
            List<Object> biggest = largestList(root);
            if (biggest == null || biggest.size() <= 1) {
                break;
            }
            int keep = Math.max(1, biggest.size() / 2);
            biggest.subList(keep, biggest.size()).clear();
            root.put("_note", NOTE);
            json = JsonParser.toJson(root);
        }
        if (json.length() > maxChars) {
            json = JsonParser.toJson(json.substring(0, maxChars) + "... [truncated]");
        }
        return json;
    }

    /** Copies maps and lists so they can be shortened without touching the caller's objects. */
    private static Object copy(Object v) {
        if (v instanceof Map<?, ?> map) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                m.put(String.valueOf(e.getKey()), copy(e.getValue()));
            }
            return m;
        }
        if (v instanceof List<?> list) {
            List<Object> l = new ArrayList<>(list.size());
            for (Object o : list) {
                l.add(copy(o));
            }
            return l;
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> largestList(Object node) {
        List<Object> best = null;
        int bestLen = -1;
        List<Object> candidates = new ArrayList<>();
        collectLists(node, candidates);
        for (Object c : candidates) {
            List<Object> l = (List<Object>) c;
            int len = JsonParser.toJson(l).length();
            if (l.size() > 1 && len > bestLen) {
                best = l;
                bestLen = len;
            }
        }
        return best;
    }

    private static void collectLists(Object node, List<Object> out) {
        if (node instanceof Map<?, ?> map) {
            for (Object v : map.values()) {
                collectLists(v, out);
            }
        } else if (node instanceof List<?> list) {
            out.add(list);
        }
    }

    private static int readBudget() {
        try {
            String v = System.getenv("COPILOT_TOOL_RESULT_MAX_CHARS");
            return v == null || v.isBlank() ? 4000 : Math.max(1000, Integer.parseInt(v.trim()));
        } catch (NumberFormatException e) {
            return 4000;
        }
    }
}
