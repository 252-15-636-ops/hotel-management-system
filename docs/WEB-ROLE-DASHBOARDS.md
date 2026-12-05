# Web staff portal: design system, charts, room details, roles and users

Written for: developers and the course instructor, to see what the web staff portal does and how it is built.

## 1. Professional interface

- **Design system** (`static/style.css`): colours, spacing, type and shadows are CSS variables. Status badges are coloured by status (green confirmed, paid or available; amber pending or in progress; red cancelled, failed or no-show; blue checked-in or occupied).
- **Layout:** on desktop, the staff menu is a left sidebar with icons, the current page highlighted, the signed-in person's name and role at the bottom. On phones it becomes a top menu. The menu shows only the pages the signed-in user's permissions allow.
- **Page headers:** breadcrumbs and a footer on every page. Messages appear under the breadcrumb.
- **Accessibility:** labels on inputs, visible focus outlines, a "skip to content" link, sufficient colour contrast, and keyboard-friendly menus (every item is a link or button).

![Admin dashboard](screenshots/web-02-admin-dashboard.png)

## 2. Money coming in (charts and payment filters)

- **Charts** (Chart.js, loaded from a CDN, drawn by `static/charts.js`): money collected per day for the last 30 days; per month for the last 12 months; payments by method (CASH, CARD, BANK_TRANSFER, MOBILE_FINANCIAL); completed versus failed payments.
- **Where:** the admin, manager and accountant dashboards, and the payments page.
- **Payments page** (`/admin/payments`): filters for date range, method, status, and search by invoice, booking or guest. A summary row shows total, count, average and failed payments. The charts follow the filter. **Export CSV** downloads the filtered list (up to 10,000 rows). The CSV is safe for spreadsheets: formula-like cells are neutralised.
- **Hotel time zone:** every "today", "this month" and payment time uses the hotel's time zone (`hotel.utc-offset=+06:00` in `application.properties`). Each database connection is set to that offset, so the date values match the hotel's own calendar wherever the database runs.
- **Indexes:** `database/06_reporting_indexes.sql` adds indexes for the payment and invoice queries. It is safe to run more than once.

![Payments with charts](screenshots/web-06-payments-charts.png)

## 3. Room details

- **Room list** (`/admin/rooms`): room numbers link to the details page. Search by room number or type, filter by status, type and floor, and switch between a table and a card view.
- **Room details** (`/admin/rooms/{id}`), read-only for reception, editable for admin and manager:
  - Room facts: type, floor, bed configuration, capacity, price, status, whether it is listed, and description.
  - A 60-day booking calendar built from `room_nights`, with booked nights and check-in and check-out days marked.
  - The current guest, if the room is checked in.
  - Upcoming bookings with links to each reservation.
  - Booking history: number of bookings and revenue (nightly rate times nights, excluding cancelled bookings).
  - Housekeeping tasks and open maintenance requests, when those tables have data.

![Room details](screenshots/web-05-room-detail.png)

## 4. Roles and users (administrator)

Roles are data, not code. They live in the `roles`, `permissions` and `role_permissions` tables, which the desktop application also uses.

**Web permissions** (added by `database/05_roles_permissions.sql`):

| Permission | Lets the user |
|------------|---------------|
| `WEB_DASHBOARD` | See a staff dashboard |
| `WEB_ROOMS_VIEW` | View rooms and room details |
| `WEB_ROOMS_EDIT` | Add, edit, set availability and remove rooms |
| `WEB_RESERVATIONS` | View and change reservations |
| `WEB_PAYMENTS` | View payments, charts and export |
| `WEB_ROOM_TYPES` | Manage room types and prices |
| `WEB_USERS` | Manage users, roles of users and passwords |
| `WEB_HOTEL` | Edit hotel information |
| `WEB_ROLES` | Manage roles and their web permissions |

**Built-in roles after the migration:**

| Role | Web permissions |
|------|-----------------|
| ADMIN | all |
| MANAGER | dashboard, rooms view and edit, reservations, payments, room types |
| RECEPTIONIST | dashboard, rooms view, reservations |
| ACCOUNTANT | dashboard, payments |
| HOUSEKEEPING, RESTAURANT, CUSTOMER | none (cannot sign in to the staff portal) |

**Roles page** (`/admin/roles`, administrator only):
- List of roles with the number of users and web permissions.
- Create a role (code, name, description) and tick its permissions, grouped by area.
- Edit the name, description and permissions. The code cannot change.
- Delete a role only if no user has it. Built-in roles (ADMIN, CUSTOMER, and the desktop roles) cannot be deleted, because the desktop application needs them.
- ADMIN always has every web permission. The CUSTOMER role can never have staff permissions. ADMIN and CUSTOMER cannot be renamed.

![Role editor](screenshots/web-11-role-form.png)

**Users page** (`/admin/users`, administrator only):
- Filter by name, username, email or role.
- Add a user: username (unique, 3 to 50 characters), full name, optional email (unique), role, and a temporary password. The new user must change the password at the first sign-in.
- On a user's page: change role, reset password (the user must change it at next sign-in), block or unblock.
- Rules: an administrator cannot remove their own administrator role or block themselves.

![Add user](screenshots/web-12-add-user.png)

**Audit log:** every change to users or roles writes a row to `audit_logs` with who, what and when. Passwords are never written to it.

## 5. Dashboards, menus and access by permission

- **Dashboards:** the four built-in roles keep their own dashboards (admin, manager, reception, accountant). Any other role gets the generic dashboard, which shows only the cards its permissions allow.
- **Menu:** each item appears only for the matching permission.
- **Page access:** the security rules check permissions loaded from the database (`WEB_...`), not role names. The first matching rule wins.
- **Sign-in:** the staff login accepts any user who holds at least one web permission. Housekeeping, restaurant and customer accounts are refused with a message that says where they should sign in.
- **Forced password change:** a user whose password was set by an administrator is taken to My account until they change it.
- **Friendly errors:** a 403 page explains that the role has no access; a 404 page offers the home page and the dashboard.
- **Paging:** long lists (rooms, reservations, payments, users) show 20 per page with page links that keep the current filters.

![Manager dashboard](screenshots/web-13-manager-dashboard.png)
![Reception dashboard](screenshots/web-14-reception-dashboard.png)
![Accountant dashboard](screenshots/web-16-accountant-dashboard.png)

Access for the seeded roles, checked on the running system:

| Page | Admin | Manager | Reception | Accountant |
|------|:-----:|:-------:|:---------:|:----------:|
| Dashboard | yes | yes | yes | yes |
| Rooms (view) | yes | yes | yes | no |
| Rooms (add, edit, delete) | yes | yes | no | no |
| Reservations | yes | yes | yes | no |
| Payments | yes | yes | no | yes |
| Room types | yes | yes | no | no |
| Users | yes | no | no | no |
| Roles | yes | no | no | no |
| Hotel info | yes | no | no | no |
| My account | yes | yes | yes | yes |

![Forbidden page for reception](screenshots/web-15-forbidden-for-reception.png)

## 6. Mobile

On phones the staff menu becomes a top menu and the cards stack in one column.

![Phone view](screenshots/web-17-mobile-dashboard.png)

## Desktop compatibility

The desktop application shares the same database and was kept compatible:
- It ignores `WEB_` permission codes and role codes that only exist on the web.
- Saving a role on the desktop does not remove web permissions.
- Users whose role exists only on the web are not listed in the desktop user list and cannot sign in there.
- Desktop tests: 82 passing.

## How it was checked

- **Automated tests:** `mvn -f hotel-web test` runs 15 tests: 8 permission-rule tests (MockMvc, real security configuration) and 7 tests for paging and CSV escaping. The desktop tests (`mvn test` in the project root) run 82 tests.
- **Running system:** every built-in role was signed in with its demo account, and its menu and page access were checked against the table above. A custom role with only the payments permission was checked too. Creating a role and a user, forcing a password change, resetting a password, and the protections (own admin role, built-in roles, roles in use) were all checked, with the audit log reviewed.
- **Screenshots** were taken with headless Chrome against the running system.

## Database scripts to run

On a new database, run in order as root: `01_schema.sql`, `02_reference_data.sql`, `03_sample_data.sql`, `04_web_extensions.sql`, `05_roles_permissions.sql`, `06_reporting_indexes.sql`. On an existing database (such as the Railway one), run only `05_roles_permissions.sql` and `06_reporting_indexes.sql`. Both are safe to run more than once.
