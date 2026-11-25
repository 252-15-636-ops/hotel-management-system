# ADR-0004: Strong authentication and session controls over convenience features

- **Status:** Accepted
- **EP2 trade-off:** Security vs. user convenience

## Context

The hotel desk workstations are shared between shifts. The system holds guest identity documents, payment records and salary data. Convenience features such as "remember me", long sessions and shared logins would expose this data.

Staff also work under pressure, so anything that slows login is a real cost. The trade-off is deliberate and should be visible in the design.

## Decision

- Passwords are hashed with BCrypt, cost factor 12 (jBCrypt). Plain-text or reversible storage is never used.
- Account lockout: 5 consecutive failed logins lock the account for 15 minutes. The failure count and lock time are stored on `users`.
- Session idle timeout: 30 minutes. After timeout the user returns to the login screen. Unsaved forms are kept in memory and restored after re-login where practical.
- No "remember me" option.
- Each user has one active session at a time. A new login ends the previous session on the same workstation.
- Every service method calls `AuthorizationService.require(...)`. The UI hides controls as a convenience, not as the security boundary.
- Sensitive data (payments, refunds, salaries) is readable only by roles listed in the permissions matrix.
- Database credentials come from `db.properties` outside source control. The file is in `.gitignore`.
- Audit log entries for login, failed login, and every sensitive change.

## Consequences

- Positive: meets NFR-06 and NFR-07. Lockout and timeout limit exposure of shared desks.
- Positive: the audit trail makes misuse visible.
- Negative: receptionists re-login more often, which adds a few seconds per shift change.
- Negative: a locked-out user needs an admin to unlock sooner than 15 minutes. The admin unlock action is included in UC-02.
- Negative: BCrypt cost 12 adds about 250 ms to each login. Acceptable, since logins are rare, and it runs in a background `Task` (ADR-0001).

## Alternatives considered

- **Remember me with long-lived tokens:** convenient, but a stolen workstation session stays valid. Rejected.
- **Single shared login per desk:** simplest, but breaks audit accountability. Rejected.
- **Biometric or hardware token:** strong, but needs hardware not available on a university PC. Rejected; listed in future work.
- **OAuth through Google or Microsoft:** good security, but needs internet access and an external account. Rejected for an offline-capable LAN app.

## Related

- [Login sequence diagram](../uml/03-sequence-diagrams.md#31-login-with-lockout)
- [Phase 1 section 12 (NFR-06, NFR-07)](../phase1/Phase1_Requirements_and_Planning.md#6-non-functional-requirements)
