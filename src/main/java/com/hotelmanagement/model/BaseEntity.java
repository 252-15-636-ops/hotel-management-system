package com.hotelmanagement.model;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Base for persisted entities. Identity is the database id: two entities with the
 * same id and class are equal. Unsaved entities have id 0.
 */
public abstract class BaseEntity {

    private long id;
    private LocalDateTime createdAt;

    protected BaseEntity() {
        this.createdAt = LocalDateTime.now();
    }

    public long getId() {
        return id;
    }

    /** Called by repositories after an insert, and when loading a row. */
    public void setId(long id) {
        this.id = id;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public boolean isNew() {
        return id == 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        BaseEntity other = (BaseEntity) o;
        return !isNew() && id == other.id;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id);
    }
}
