package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.security.SessionContext;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Writes audit entries inside the caller's transaction and reads the log for the audit screen (FR-13). */
public final class AuditService {

    private final SystemRepository repo = new SystemRepository();
    private final AuthorizationService auth = new AuthorizationService();

    /** Records an action by the signed-in user. Called inside a service transaction. */
    public void record(Connection c, String action, String entityType, Long entityId, String detail)
            throws SQLException {
        Session session = SessionContext.current().orElse(null);
        Long userId = session == null ? null : session.getUser().getId();
        String username = session == null ? "system" : session.getUser().getUsername();
        repo.audit(c, userId, username, action, entityType, entityId, detail);
    }

    public List<SystemRepository.AuditRow> recent(int limit) throws HotelException {
        auth.require(Permission.AUDIT_VIEW);
        return Database.read(c -> repo.recentAudit(c, limit));
    }

    /** Used by services that run without a session (login, scheduled jobs). */
    public void recordSystem(Connection c, String action, String detail) throws SQLException {
        repo.audit(c, null, "system", action, null, null, detail);
    }

    static void requireAuditView(AuthorizationService auth) throws AuthorizationException {
        auth.require(Permission.AUDIT_VIEW);
    }
}
