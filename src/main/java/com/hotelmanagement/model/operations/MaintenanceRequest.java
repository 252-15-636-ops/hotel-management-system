package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;

import java.time.LocalDateTime;

/** A fault reported against a room. URGENT requests take the room out of service. */
public final class MaintenanceRequest extends BaseEntity {

    public enum Priority { LOW, MEDIUM, HIGH, URGENT }

    public enum Status { OPEN, IN_PROGRESS, RESOLVED }

    private final long roomId;
    private final Priority priority;
    private final String description;
    private Status status = Status.OPEN;
    private LocalDateTime resolvedAt;

    public MaintenanceRequest(long roomId, Priority priority, String description) throws ValidationException {
        if (priority == null) {
            throw new ValidationException("Priority is required");
        }
        if (description == null || description.isBlank() || description.length() > 500) {
            throw new ValidationException("Describe the problem (1 to 500 characters)");
        }
        this.roomId = roomId;
        this.priority = priority;
        this.description = description.trim();
    }

    public long getRoomId() {
        return roomId;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getDescription() {
        return description;
    }

    public Status getStatus() {
        return status;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public void startWork() throws InvalidReservationException {
        if (status != Status.OPEN) {
            throw new InvalidReservationException("Only an open request can be started");
        }
        status = Status.IN_PROGRESS;
    }

    public void resolve(LocalDateTime now) throws InvalidReservationException {
        if (status == Status.RESOLVED) {
            throw new InvalidReservationException("Request is already resolved");
        }
        status = Status.RESOLVED;
        resolvedAt = now;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }
}
