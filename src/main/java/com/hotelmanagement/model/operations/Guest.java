package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.contract.Searchable;

/** A guest profile. Identity document is optional, but if given it must be complete. */
public final class Guest extends BaseEntity {

    public enum IdType { PASSPORT, NID, DRIVING_LICENSE, OTHER }

    private String fullName;
    private String phone;
    private String email;
    private String address;
    private String nationality;
    private IdType idType;
    private String idNumber;

    public Guest(String fullName, String phone) throws ValidationException {
        setFullName(fullName);
        setPhone(phone);
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) throws ValidationException {
        if (fullName == null || fullName.isBlank() || fullName.length() > 120) {
            throw new ValidationException("Guest name is required (max 120 characters)");
        }
        this.fullName = fullName.trim();
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) throws ValidationException {
        if (phone == null || !phone.trim().matches("\\+?[0-9][0-9 -]{6,18}[0-9]")) {
            throw new ValidationException("Phone number must have 8 to 20 digits (spaces, dashes and + allowed)");
        }
        this.phone = phone.trim();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) throws ValidationException {
        if (email == null || email.isBlank()) {
            this.email = null;
            return;
        }
        if (!email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new ValidationException("Email address is not valid");
        }
        this.email = email.trim();
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = (address == null || address.isBlank()) ? null : address.trim();
    }

    public String getNationality() {
        return nationality;
    }

    public void setNationality(String nationality) {
        this.nationality = (nationality == null || nationality.isBlank()) ? null : nationality.trim();
    }

    public IdType getIdType() {
        return idType;
    }

    public String getIdNumber() {
        return idNumber;
    }

    /** Sets the ID document. Both parts are required together, or neither. */
    public void setIdentity(IdType type, String number) throws ValidationException {
        boolean hasNumber = number != null && !number.isBlank();
        if (type == null && !hasNumber) {
            this.idType = null;
            this.idNumber = null;
            return;
        }
        if (type == null || !hasNumber) {
            throw new ValidationException("Enter both the ID type and the ID number, or leave both empty");
        }
        this.idType = type;
        this.idNumber = number.trim();
    }

    public boolean hasVerifiedIdentity() {
        return idType != null && idNumber != null;
    }

    /** Used by repositories when loading a row. */
    public void restoreIdentity(IdType type, String number) {
        this.idType = type;
        this.idNumber = number;
    }

    @Override
    public String toString() {
        return fullName;
    }

    /** Matching used by the guest search box. */
    public static boolean matches(Guest g, String query) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.toLowerCase();
        return g.fullName.toLowerCase().contains(q)
                || g.phone.contains(q)
                || (g.email != null && g.email.toLowerCase().contains(q))
                || (g.idNumber != null && g.idNumber.toLowerCase().contains(q));
    }
}
