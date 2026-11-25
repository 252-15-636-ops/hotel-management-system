package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDate;

/** Staff record. Salary is visible only with the SALARY_VIEW permission (NFR-07). */
public final class Employee extends BaseEntity {

    public enum Status { ACTIVE, ON_LEAVE, TERMINATED }

    private final String fullName;
    private final String designation;
    private final String departmentName;
    private final Money monthlySalary;
    private final LocalDate joinedOn;
    private final Long userId;
    private Status status = Status.ACTIVE;

    public Employee(String fullName, String designation, String departmentName, Money monthlySalary,
                    LocalDate joinedOn, Long userId) throws ValidationException {
        if (fullName == null || fullName.isBlank()) {
            throw new ValidationException("Employee name is required");
        }
        if (designation == null || designation.isBlank()) {
            throw new ValidationException("Designation is required");
        }
        if (monthlySalary == null || monthlySalary.isNegative()) {
            throw new ValidationException("Monthly salary must be zero or more");
        }
        if (joinedOn == null) {
            throw new ValidationException("Joining date is required");
        }
        this.fullName = fullName.trim();
        this.designation = designation.trim();
        this.departmentName = departmentName;
        this.monthlySalary = monthlySalary;
        this.joinedOn = joinedOn;
        this.userId = userId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getDesignation() {
        return designation;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public Money getMonthlySalary() {
        return monthlySalary;
    }

    public LocalDate getJoinedOn() {
        return joinedOn;
    }

    public Long getUserId() {
        return userId;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }
}
