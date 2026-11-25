package com.hotelmanagement.model.contract;

import java.util.List;

/** Something that can be filtered by free text. Used by the reusable DataTable search box. */
public interface Searchable<T> {

    /** Returns items whose searchable fields contain the query, case-insensitively. */
    List<T> search(String query);
}
