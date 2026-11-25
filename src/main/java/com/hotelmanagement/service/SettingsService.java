package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.Map;

/** Hotel settings. Each key has its own validation rule (FR-02, Phase 1 section 4.3). */
public final class SettingsService {

    private final SystemRepository repo = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public SettingsService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public Map<String, String> all() throws HotelException {
        auth.require(Permission.SETTINGS_VIEW);
        return Database.read(repo::settings);
    }

    public void save(String key, String value) throws HotelException {
        auth.require(Permission.SETTINGS_MANAGE);
        String checked = validate(key, value == null ? "" : value.trim());
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            repo.saveSetting(c, key, checked, userId);
            audit.record(c, "SETTING_CHANGED", "SETTING", null, key + " = " + checked);
            return null;
        });
    }

    /** Tax rate as a BigDecimal, read from the database inside the caller's connection. */
    public static BigDecimal taxRate(Map<String, String> settings) {
        return new BigDecimal(settings.getOrDefault("billing.tax_rate", "0"));
    }

    static String validate(String key, String value) throws ValidationException {
        switch (key) {
            case "billing.tax_rate" -> {
                BigDecimal rate = parseDecimal(value, key);
                if (rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
                    throw new ValidationException("Tax rate must be between 0 and 100");
                }
                return rate.toPlainString();
            }
            case "auth.max_failed_logins", "auth.lock_minutes", "auth.session_minutes", "housekeeping.stuck_hours" -> {
                int n = parseInt(value, key);
                if (n < 1 || n > 1440) {
                    throw new ValidationException("Value must be between 1 and 1440");
                }
                return String.valueOf(n);
            }
            case "checkin.default_time", "checkout.default_time" -> {
                if (!value.matches("([01]\\d|2[0-3]):[0-5]\\d")) {
                    throw new ValidationException("Time must be in 24-hour format HH:mm");
                }
                return value;
            }
            case "hotel.name" -> {
                if (value.isBlank() || value.length() > 120) {
                    throw new ValidationException("Hotel name is required (max 120 characters)");
                }
                return value;
            }
            case "hotel.currency" -> {
                if (!value.matches("[A-Z]{3}")) {
                    throw new ValidationException("Currency must be a 3-letter code such as BDT or USD");
                }
                return value;
            }
            default -> throw new ValidationException("Unknown setting: " + key);
        }
    }

    private static BigDecimal parseDecimal(String value, String key) throws ValidationException {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new ValidationException(key + " must be a number");
        }
    }

    private static int parseInt(String value, String key) throws ValidationException {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new ValidationException(key + " must be a whole number");
        }
    }
}
