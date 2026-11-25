package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.model.BaseEntity;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A cleaning, inspection or turndown job for one room. */
public final class HousekeepingTask extends BaseEntity {

    public enum Type { CLEANING, INSPECTION, TURNDOWN }

    public enum Status { PENDING, IN_PROGRESS, DONE, CANCELLED }

    private final long roomId;
    private final Type type;
    private final LocalDate scheduledDate;
    private Long assignedEmployeeId;
    private Status status = Status.PENDING;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String notes;

    public HousekeepingTask(long roomId, Type type, LocalDate scheduledDate) {
        this.roomId = roomId;
        this.type = type;
        this.scheduledDate = scheduledDate;
    }

    public long getRoomId() {
        return roomId;
    }

    public Type getType() {
        return type;
    }

    public LocalDate getScheduledDate() {
        return scheduledDate;
    }

    public Long getAssignedEmployeeId() {
        return assignedEmployeeId;
    }

    public void assignTo(Long employeeId) {
        this.assignedEmployeeId = employeeId;
    }

    public Status getStatus() {
        return status;
    }

    public void start(LocalDateTime now) throws InvalidReservationException {
        if (status != Status.PENDING) {
            throw new InvalidReservationException("Only a pending task can be started (status is " + status + ")");
        }
        status = Status.IN_PROGRESS;
        startedAt = now;
    }

    public void complete(LocalDateTime now) throws InvalidReservationException {
        if (status != Status.IN_PROGRESS && status != Status.PENDING) {
            throw new InvalidReservationException("Task is already " + status);
        }
        status = Status.DONE;
        completedAt = now;
    }

    public void cancel() throws InvalidReservationException {
        if (status == Status.DONE) {
            throw new InvalidReservationException("A completed task cannot be cancelled");
        }
        status = Status.CANCELLED;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = (notes == null || notes.isBlank()) ? null : notes.trim();
    }
}
