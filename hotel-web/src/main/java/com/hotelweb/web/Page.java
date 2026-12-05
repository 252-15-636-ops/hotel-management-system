package com.hotelweb.web;

import java.util.List;

/**
 * One page of a list: 20 items per page. Lists are small enough to load in full and then cut to the page,
 * so the page count and total are always exact.
 */
public final class Page<T> {

    public static final int SIZE = 20;

    private final List<T> items;
    private final int page;
    private final int pages;
    private final int total;

    private Page(List<T> items, int page, int pages, int total) {
        this.items = items;
        this.page = page;
        this.pages = pages;
        this.total = total;
    }

    /** Returns the requested page. A missing or invalid page number gives the first page; too large gives the last. */
    public static <T> Page<T> of(List<T> all, String pageParam) {
        int total = all.size();
        int pages = Math.max(1, (total + SIZE - 1) / SIZE);
        int page = 1;
        try {
            page = pageParam == null ? 1 : Integer.parseInt(pageParam.trim());
        } catch (NumberFormatException ignored) {
            page = 1;
        }
        page = Math.min(Math.max(1, page), pages);
        int from = (page - 1) * SIZE;
        int to = Math.min(total, from + SIZE);
        return new Page<>(all.subList(from, to), page, pages, total);
    }

    public List<T> getItems() { return items; }
    public int getPage() { return page; }
    public int getPages() { return pages; }
    public int getTotal() { return total; }
    public int getSize() { return SIZE; }
    public int getFrom() { return total == 0 ? 0 : (page - 1) * SIZE + 1; }
    public int getTo() { return total == 0 ? 0 : (page - 1) * SIZE + items.size(); }
    public boolean isHasPrev() { return page > 1; }
    public boolean isHasNext() { return page < pages; }
}
