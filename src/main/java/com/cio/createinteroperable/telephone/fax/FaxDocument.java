package com.cio.createinteroperable.telephone.fax;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A fax: a title, an owner, and pages of plain text laid out by the sender (a CC: Tweaked
 * printed page is 25 characters by 21 lines; a fax machine prints each page as one sheet).
 * The sending phone's number and label are stamped on it when it leaves.
 *
 * <p>Built from a Lua table {@code {title=, owner=, pages={"...", ...}}} or a plain string
 * (one page), see {@link #fromLua}.</p>
 */
public record FaxDocument(String title, String owner, List<String> pages, String fromNumber, String fromLabel) {

    public static final int MAX_PAGES = 256;
    public static final int MAX_PAGE_CHARS = 4096;
    public static final int MAX_TOTAL_CHARS = 256 * 1024;
    public static final int MAX_TITLE = 100;

    public FaxDocument {
        pages = List.copyOf(pages);
    }

    /** Characters on the line: the pages and the title, each page at least one. */
    public int bytes() {
        int total = title.length() + owner.length();
        for (String page : pages) {
            total += Math.max(1, page.length());
        }
        return total;
    }

    /** The same fax, stamped with the sending phone. */
    public FaxDocument from(String number, String label) {
        return new FaxDocument(title, owner, pages, number, label);
    }

    /** What a computer gets: {@code {title=, owner=, pages={...}, from=, fromLabel=, bytes=}}. */
    public Map<String, Object> toLua() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("title", title);
        out.put("owner", owner);
        out.put("pages", new ArrayList<>(pages));
        out.put("from", fromNumber);
        out.put("fromLabel", fromLabel);
        out.put("bytes", bytes());
        return out;
    }

    /**
     * A fax from a Lua value: a string (one page) or a table with {@code pages} (a list of
     * strings) and optional {@code title} / {@code owner}.
     *
     * @throws IllegalArgumentException with a message for the script when it doesn't fit
     */
    public static FaxDocument fromLua(Object value) {
        if (value instanceof String text) {
            return check(new FaxDocument("", "", List.of(text), "", ""));
        }
        if (!(value instanceof Map<?, ?> table)) {
            throw new IllegalArgumentException("fax needs a string or a table with pages");
        }
        String title = text(table.get("title"));
        String owner = text(table.get("owner"));
        Object rawPages = table.get("pages");
        List<String> pages = new ArrayList<>();
        if (rawPages instanceof String one) {
            pages.add(one);
        } else if (rawPages instanceof Map<?, ?> list) {
            TreeMap<Integer, String> ordered = new TreeMap<>();
            for (Map.Entry<?, ?> e : list.entrySet()) {
                if (e.getKey() instanceof Number n && e.getValue() instanceof String page) {
                    ordered.put(n.intValue(), page);
                }
            }
            pages.addAll(ordered.values());
        } else if (rawPages instanceof List<?> list) {
            for (Object page : list) {
                pages.add(text(page));
            }
        }
        if (pages.isEmpty()) {
            throw new IllegalArgumentException("fax has no pages");
        }
        return check(new FaxDocument(title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title,
                owner.length() > MAX_TITLE ? owner.substring(0, MAX_TITLE) : owner, pages, "", ""));
    }

    private static String text(Object value) {
        return value instanceof String s ? s : value == null ? "" : String.valueOf(value);
    }

    private static FaxDocument check(FaxDocument doc) {
        if (doc.pages.size() > MAX_PAGES) {
            throw new IllegalArgumentException("fax has more than " + MAX_PAGES + " pages");
        }
        for (String page : doc.pages) {
            if (page.length() > MAX_PAGE_CHARS) {
                throw new IllegalArgumentException("a fax page is longer than " + MAX_PAGE_CHARS + " characters");
            }
        }
        if (doc.bytes() > MAX_TOTAL_CHARS) {
            throw new IllegalArgumentException("fax is larger than " + MAX_TOTAL_CHARS + " characters");
        }
        return doc;
    }
}
