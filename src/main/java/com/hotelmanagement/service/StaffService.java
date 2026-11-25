package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Employee;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.StaffRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Employees, attendance, leave and performance (FR-10). Salary is hidden unless SALARY_VIEW is held. */
public final class StaffService {

    private final StaffRepository staff = new StaffRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public StaffService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<StaffRepository.EmployeeRow> employees() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        boolean seeSalary = auth.can(Permission.SALARY_VIEW);
        return Database.read(c -> staff.listEmployees(c, seeSalary));
    }

    public List<String> departments() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(staff::departmentNames);
    }

    public long addEmployee(String fullName, String designation, String department, BigDecimal salary,
                            LocalDate joinedOn) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        Employee e = new Employee(fullName, designation, department, Money.of(salary), joinedOn, null);
        return Database.transact(c -> {
            long id = staff.insertEmployee(c, e, staff.departmentId(c, department));
            audit.record(c, "EMPLOYEE_ADDED", "EMPLOYEE", id, fullName);
            return id;
        });
    }

    /** Records today's attendance. Status is PRESENT, LATE, ABSENT or ON_LEAVE. */
    public void markAttendance(long employeeId, String status) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (!List.of("PRESENT", "LATE", "ABSENT", "ON_LEAVE").contains(status)) {
            throw new ValidationException("Unknown attendance status " + status);
        }
        Database.transact(c -> {
            staff.upsertAttendance(c, employeeId, LocalDate.now(), status);
            audit.record(c, "ATTENDANCE", "EMPLOYEE", employeeId, status);
            return null;
        });
    }

    public List<String> attendanceToday() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(c -> staff.attendanceFor(c, LocalDate.now()));
    }

    public long requestLeave(long employeeId, String type, LocalDate start, LocalDate end, String reason)
            throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (end.isBefore(start)) {
            throw new ValidationException("Leave end date cannot be before the start date");
        }
        return Database.transact(c -> {
            long id = staff.insertLeave(c, employeeId, type, start, end, reason);
            audit.record(c, "LEAVE_REQUESTED", "LEAVE", id, type + " " + start + " to " + end);
            return id;
        });
    }

    public List<StaffRepository.LeaveRow> leaves(String status) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(c -> staff.listLeaves(c, status));
    }

    public void decideLeave(long leaveId, boolean approve) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            staff.decideLeave(c, leaveId, approve ? "APPROVED" : "REJECTED", userId);
            audit.record(c, approve ? "LEAVE_APPROVED" : "LEAVE_REJECTED", "LEAVE", leaveId, null);
            return null;
        });
    }

    public void recordPerformance(long employeeId, LocalDate start, LocalDate end, double score, String comment)
            throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (score < 0 || score > 100) {
            throw new ValidationException("Score must be between 0 and 100");
        }
        if (end.isBefore(start)) {
            throw new ValidationException("Period end cannot be before period start");
        }
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            staff.insertPerformance(c, employeeId, start, end, score, comment, userId);
            audit.record(c, "PERFORMANCE_RECORDED", "EMPLOYEE", employeeId, "score " + score);
            return null;
        });
    }
}
