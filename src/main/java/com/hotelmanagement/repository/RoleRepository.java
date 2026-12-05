package com.hotelmanagement.repository;

import com.hotelmanagement.model.Permission;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.Set;

/** Reads and replaces the permissions held by a role (role_permissions). */
public final class RoleRepository {

    public Set<Permission> grantedPermissions(Connection c, String roleCode) throws SQLException {
        Set<Permission> set = EnumSet.noneOf(Permission.class);
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT p.code FROM role_permissions rp
                  JOIN roles r ON r.id = rp.role_id
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE r.code = ?
                """)) {
            ps.setString(1, roleCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String code = rs.getString(1);
                    // Web portal permissions (WEB_...) are not desktop permissions and are skipped.
                    if (Permission.isKnown(code)) {
                        set.add(Permission.valueOf(code));
                    }
                }
            }
        }
        return set;
    }

    /**
     * Removes the role's desktop permissions and inserts the chosen ones. Runs in the caller's transaction.
     * Web portal permissions (WEB_...) are left untouched, so saving a role on the desktop never removes web access.
     */
    public void replacePermissions(Connection c, String roleCode, Set<Permission> permissions) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                DELETE rp FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE rp.role_id = (SELECT id FROM roles WHERE code = ?) AND LEFT(p.code, 4) <> 'WEB_'
                """)) {
            ps.setString(1, roleCode);
            ps.executeUpdate();
        }
        for (Permission p : permissions) {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO role_permissions (role_id, permission_id)
                    SELECT r.id, p.id FROM roles r, permissions p WHERE r.code = ? AND p.code = ?
                    """)) {
                ps.setString(1, roleCode);
                ps.setString(2, p.name());
                ps.executeUpdate();
            }
        }
    }
}
