# Web application: role dashboards and menus

Written for: developers and the course instructor, to see how the staff roles were added to the web application.

## What changed

- **One staff sign-in.** `/admin-login` accepts the four staff roles: ADMIN, MANAGER, RECEPTIONIST and ACCOUNTANT. HOUSEKEEPING, RESTAURANT and CUSTOMER accounts are signed out again and see a message that says where they should sign in. The customer login (`/user-login`) is unchanged.
- **A dashboard per role.** `GET /admin` shows a different page for each role.
- **A menu per role.** The top bar lists only the pages that role may use, and shows the role name.
- **Page access per role.** The rules are in `SecurityConfig`. The first matching rule wins.
- **No database change.** All figures come from the existing tables (`rooms`, `reservations`, `payments`, `invoices`, `reservation_rooms`, `guests`).
- **Same look.** The new pages reuse the existing CSS classes (`grid`, `card stat`, `table-wrap`, `badge`, `actions`).

## Dashboards

| Role | Page | What it shows |
|------|------|---------------|
| ADMIN | `admin/dashboard.html` (unchanged) | Totals for rooms, reservations, customers and revenue, and the latest reservations |
| MANAGER | `admin/dashboard-manager.html` | Occupancy %, available / booked / maintenance rooms, arrivals and departures today, bookings waiting for confirmation, money collected today and this month, this month's money by payment method, list of pending bookings |
| RECEPTIONIST | `admin/dashboard-reception.html` | Arrivals today, departures today, guests checked in, rooms available now, bookings to confirm; lists of arrivals today, departures today and available rooms |
| ACCOUNTANT | `admin/dashboard-accountant.html` | Collected today, this month and in total; invoices not fully paid; balance still owed; failed payments; list of invoices with a balance; latest payments |

Definitions used in the figures:
- **Occupancy %** = rooms with status OCCUPIED or RESERVED, divided by active rooms.
- **Arrivals today** = reservations with status CONFIRMED and check-in date today.
- **Departures today** = reservations with status CHECKED_IN and check-out date today.
- **Unpaid invoices** = invoices with status OPEN or PARTIALLY_PAID.

## Menu and page access

| Page | ADMIN | MANAGER | RECEPTIONIST | ACCOUNTANT |
|------|:-----:|:-------:|:------------:|:----------:|
| Dashboard (`/admin`) | yes | yes | yes | yes |
| My account (`/admin/account`) | yes | yes | yes | yes |
| Rooms list (`GET /admin/rooms`) | yes | yes | yes | no |
| Add, edit, availability, delete rooms (`/admin/rooms/**`) | yes | yes | no | no |
| Reservations (`/admin/reservations/**`) | yes | yes | yes | no |
| Payments (`/admin/payments`) | yes | yes | no | yes |
| Room types (`/admin/room-types/**`) | yes | yes | no | no |
| Users (`/admin/users/**`) | yes | no | no | no |
| Hotel info (`/admin/hotel`) | yes | no | no | no |

On the rooms page, reception does not see the **Add new room** button, or the **Actions** column (edit, availability and delete).

Any path not listed above is limited to ADMIN.

## How it was checked

The web application was built with `mvn -f hotel-web package`, started, and each account was tested with real sign-ins:

- Sign-in: ADMIN, MANAGER, RECEPTIONIST and ACCOUNTANT reach `/admin`. HOUSEKEEPING and RESTAURANT are redirected to `/admin-login?wrongportal`.
- Each role sees its own dashboard heading and top-bar label.
- Access codes: reception gets 403 on `/admin/rooms/new`, `/admin/payments`, `/admin/users` and `/admin/hotel`. Accountant gets 403 on `/admin/rooms` and `/admin/reservations`. Manager gets 403 on `/admin/users` and `/admin/hotel`.
- An admin account signing in on the customer login is redirected to `/user-login?wrongportal`.

## Notes

- Each account has one role, so the dashboard is chosen from that role.
- Staff use the same demo passwords listed in `database/README.md`. Change them before the system is shown to anyone else.
- Customer accounts keep the customer area and are unaffected by this change.
