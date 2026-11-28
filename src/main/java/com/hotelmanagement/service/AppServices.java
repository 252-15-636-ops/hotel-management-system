package com.hotelmanagement.service;

import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.PasswordHasher;

/**
 * Creates each service once and shares it with the screens. This is manual wiring through
 * constructors (ADR-0003), not a framework, so the dependencies are visible in the code.
 */
public final class AppServices {

    private static volatile AppServices instance;

    public final PasswordHasher hasher = new PasswordHasher();
    public final AuthorizationService auth = new AuthorizationService();
    public final AuditService audit = new AuditService();
    public final AuthService authService = new AuthService(hasher);
    public final RoomService rooms = new RoomService(auth, audit);
    public final GuestService guests = new GuestService(auth, audit);
    public final ReservationService reservations = new ReservationService(auth, audit);
    public final FrontDeskService frontDesk = new FrontDeskService(auth, audit);
    public final BillingService billing = new BillingService(auth, audit);
    public final RestaurantService restaurant = new RestaurantService(auth, audit);
    public final HousekeepingService housekeeping = new HousekeepingService(auth, audit);
    public final StaffService staff = new StaffService(auth, audit);
    public final InventoryService inventory = new InventoryService(auth, audit);
    public final UserAdminService users = new UserAdminService(hasher, auth, audit);
    public final SettingsService settings = new SettingsService(auth, audit);
    public final ReportService reports = new ReportService(auth, audit);
    public final RoleAdminService roleAdmin = new RoleAdminService(auth, audit);

    private AppServices() {
    }

    public static AppServices get() {
        if (instance == null) {
            synchronized (AppServices.class) {
                if (instance == null) {
                    instance = new AppServices();
                }
            }
        }
        return instance;
    }
}
