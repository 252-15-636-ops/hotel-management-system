package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.HousekeepingRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Cleaning tasks, room readiness and maintenance requests (FR-08).
 * Housekeeping staff see only their own tasks, enforced here, not just on screen.
 */
public final class HousekeepingService {

    private final HousekeepingRepository hk = new HousekeepingRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public HousekeepingService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    /** Tasks for the screen. Housekeeping staff without the manage permission see only their own. */
    public List<HousekeepingRepository.TaskRow> tasks(String status) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        boolean manager = auth.can(Permission.HOUSEKEEPING_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.read(c -> {
            Long employeeId = null;
            if (!manager) {
                employeeId = hk.employeeIdForUser(c, userId).orElse(-1L);
            }
            return hk.listTasks(c, status, employeeId);
        });
    }

    public long createTask(long roomId, HousekeepingTask.Type type, LocalDate date, Long employeeId, String notes)
            throws HotelException {
        auth.require(Permission.HOUSEKEEPING_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            long id = hk.insertTask(c, roomId, type, date, employeeId, notes, userId);
            audit.record(c, "TASK_CREATED", "HOUSEKEEPING_TASK", id, type + " for room " + roomId);
            return id;
        });
    }

    /** Assigns an open task to a staff member. Only managers can assign. */
    public void assign(long taskId, long employeeId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_MANAGE);
        Database.transact(c -> {
            HousekeepingTask task = hk.findTask(c, taskId).orElseThrow(() -> new ValidationException("Task not found"));
            task.assignTo(employeeId);
            hk.saveTask(c, task, null, null);
            audit.record(c, "TASK_ASSIGNED", "HOUSEKEEPING_TASK", taskId, "employee " + employeeId);
            return null;
        });
    }

    public void start(long taskId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            HousekeepingTask task = loadOwnedTask(c, taskId, userId);
            LocalDateTime now = LocalDateTime.now();
            task.start(now);
            hk.saveTask(c, task, now, null);
            audit.record(c, "TASK_STARTED", "HOUSEKEEPING_TASK", taskId, null);
            return null;
        });
    }

    /** Completes a cleaning task. The room becomes AVAILABLE unless it has a serious open fault. */
    public void complete(long taskId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            HousekeepingTask task = loadOwnedTask(c, taskId, userId);
            LocalDateTime now = LocalDateTime.now();
            task.complete(now);
            hk.saveTask(c, task, task.getStartedAt(), now);
            if (task.getType() == HousekeepingTask.Type.CLEANING) {
                Room room = rooms.findById(c, task.getRoomId()).orElseThrow();
                if (room.getStatus() == RoomStatus.CLEANING) {
                    RoomStatus next = hk.hasOpenSeriousFault(c, room.getId()) ? RoomStatus.MAINTENANCE : RoomStatus.AVAILABLE;
                    room.changeStatus(next);
                    rooms.updateStatus(c, room.getId(), next);
                }
            }
            audit.record(c, "TASK_DONE", "HOUSEKEEPING_TASK", taskId, null);
            return null;
        });
    }

    /** Reports a fault. URGENT takes the room out of service immediately. */
    public long reportMaintenance(long roomId, MaintenanceRequest.Priority priority, String description)
            throws HotelException {
        auth.require(Permission.MAINTENANCE_REPORT);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            MaintenanceRequest request = new MaintenanceRequest(roomId, priority, description);
            long id = hk.insertMaintenance(c, roomId, request, userId);
            if (priority == MaintenanceRequest.Priority.URGENT) {
                Room room = rooms.findById(c, roomId).orElseThrow();
                if (room.getStatus() != RoomStatus.MAINTENANCE) {
                    room.changeStatus(RoomStatus.MAINTENANCE);
                    rooms.updateStatus(c, roomId, RoomStatus.MAINTENANCE);
                }
            }
            system.notify(c, null, "Maintenance " + priority, "Room " + roomId + ": " + description);
            audit.record(c, "MAINTENANCE_REPORTED", "ROOM", roomId, priority + " " + description);
            return id;
        });
    }

    public List<HousekeepingRepository.MaintenanceRow> maintenance(boolean openOnly) throws HotelException {
        auth.require(Permission.MAINTENANCE_REPORT);
        return Database.read(c -> hk.listMaintenance(c, openOnly));
    }

    /** Resolves a fault. The room moves to CLEANING for a final clean and check before it is sold again. */
    public void resolveMaintenance(long requestId) throws HotelException {
        auth.require(Permission.MAINTENANCE_MANAGE);
        Database.transact(c -> {
            long roomId = hk.roomIdForMaintenance(c, requestId).orElseThrow(() -> new ValidationException("Request not found"));
            hk.updateMaintenanceStatus(c, requestId, "RESOLVED");
            if (!hk.hasOpenSeriousFault(c, roomId)) {
                Room room = rooms.findById(c, roomId).orElseThrow();
                if (room.getStatus() == RoomStatus.MAINTENANCE) {
                    room.changeStatus(RoomStatus.CLEANING);
                    rooms.updateStatus(c, roomId, RoomStatus.CLEANING);
                    hk.insertTask(c, roomId, HousekeepingTask.Type.INSPECTION, LocalDate.now(), null,
                            "Inspection after repair", SessionContext.require().getUser().getId());
                }
            }
            audit.record(c, "MAINTENANCE_RESOLVED", "ROOM", roomId, "request " + requestId);
            return null;
        });
    }

    private HousekeepingTask loadOwnedTask(java.sql.Connection c, long taskId, long userId) throws Exception {
        HousekeepingTask task = hk.findTask(c, taskId).orElseThrow(() -> new ValidationException("Task not found"));
        boolean manager = auth.can(Permission.HOUSEKEEPING_MANAGE);
        if (!manager) {
            Optional<Long> myEmployee = hk.employeeIdForUser(c, userId);
            if (myEmployee.isEmpty() || !myEmployee.get().equals(task.getAssignedEmployeeId())) {
                throw new AuthorizationException("This task is not assigned to you");
            }
        }
        if (task.getStatus() == HousekeepingTask.Status.CANCELLED) {
            throw new InvalidReservationException("This task was cancelled");
        }
        return task;
    }
}
