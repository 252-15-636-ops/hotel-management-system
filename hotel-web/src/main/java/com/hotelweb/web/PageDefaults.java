package com.hotelweb.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

/** Values every page needs: the current address (for the menu), and the current filters (for paging links). */
@ControllerAdvice
public class PageDefaults {

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }

    /**
     * The current query string without the page number, ending with "&" when not empty,
     * so that a pager link can add page=N to it.
     */
    @ModelAttribute("pageQuery")
    public String pageQuery(HttpServletRequest request) {
        Map<String, String[]> params = request.getParameterMap();
        if (params.isEmpty()) {
            return "";
        }
        String query = params.entrySet().stream()
                .filter(e -> !"page".equals(e.getKey()))
                .flatMap(e -> java.util.Arrays.stream(e.getValue())
                        .map(v -> encode(e.getKey()) + "=" + encode(v)))
                .collect(Collectors.joining("&"));
        return query.isEmpty() ? "" : query + "&";
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
