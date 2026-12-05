# Database Setup

Written for: team members setting up the project on a new machine.

## Requirements

- MySQL 8.0 or 8.4 (InnoDB, utf8mb4).
- The `mysql` command-line client (ships with MySQL Server), or MySQL Workbench.

## Fresh install

From this `database` folder:

```powershell
mysql -u root -p < 01_schema.sql
mysql -u root -p < 02_reference_data.sql
mysql -u root -p < 03_sample_data.sql
mysql -u root -p < 04_web_extensions.sql
mysql -u root -p < 05_roles_permissions.sql
mysql -u root -p < 06_reporting_indexes.sql
```

On a database that already exists (for example the hosted one), run only `05_roles_permissions.sql` and `06_reporting_indexes.sql`. Both can be run more than once.

Or from inside the MySQL shell:

```sql
SOURCE 01_schema.sql;
SOURCE 02_reference_data.sql;
SOURCE 03_sample_data.sql;
```

Then run `04_verify.sql` and compare with the expected values in its comments.

**Warning:** `01_schema.sql` drops and recreates all tables in `hotel_management`. Do not run it on a database that contains real data.

## Application database user

Do not let the application connect as `root`. Create a limited user:

```sql
CREATE USER 'hms_app'@'localhost' IDENTIFIED BY 'choose-a-strong-password';
GRANT SELECT, INSERT, UPDATE, DELETE ON hotel_management.* TO 'hms_app'@'localhost';
FLUSH PRIVILEGES;
```

Schema changes are not granted to the application user. Run migrations as `root`.

## Credentials file

The application reads database credentials from a file outside the source tree. The file is never committed (see `.gitignore`).

Location: `%USERPROFILE%\.hotel-management\db.properties`

```properties
db.url=jdbc:mysql://localhost:3306/hotel_management?sslMode=REQUIRED&serverTimezone=UTC
db.user=hms_app
db.password=choose-a-strong-password
```

## Demo accounts

Created by `03_sample_data.sql`. The application sets the passwords on first run (Phase 8). Shown here so the evaluator can log in:

| Username | Role | Demo password |
|----------|------|---------------|
| admin | Administrator | `Admin@123` |
| manager | Manager | `Manager@123` |
| reception | Receptionist | `Reception@123` |
| accounts | Accountant | `Accounts@123` |
| housekeeping | Housekeeping Staff | `Housekeeping@123` |
| restaurant | Restaurant Staff | `Restaurant@123` |

These are for the lab demonstration only.

## Schema summary

| Area | Tables |
|------|--------|
| Security | roles, permissions, role_permissions, users |
| Staff | departments, employees, attendance, leaves, staff_performance |
| Guests | guests |
| Rooms | room_types, rooms, room_amenities, room_amenity_map, room_images |
| Bookings | reservations, reservation_rooms, room_nights, check_ins, check_outs |
| Restaurant | menu_categories, menu_items, restaurant_orders, restaurant_order_items |
| Billing | invoices, invoice_items, payments, refunds |
| Operations | housekeeping_tasks, maintenance_requests |
| Inventory | inventory_categories, suppliers, inventory_items, stock_transactions |
| Finance and admin | expenses, audit_logs, notifications, hotel_settings |

Total: 38 tables.

## Key design points

- **Double-booking backstop:** `room_nights` has primary key `(room_id, stay_date)`. See [ADR-0002](../docs/adr/0002-booking-consistency-with-row-locks.md).
- **Stored aggregates:** `invoices.paid_amount` and `balance_due` are updated in the same transaction as each payment or refund. `04_verify.sql` checks them. See [ADR-0005](../docs/adr/0005-performance-vs-data-normalization.md).
- **Append-only audit:** `audit_logs` has triggers that reject `UPDATE` and `DELETE`.
- **Check constraints:** dates, non-negative money, stock never below zero, a check-in requires verified ID, a room in `CLEANING` cannot be a `DONE` task without a completion time, and so on.
- **Money:** `DECIMAL(12,2)` everywhere.
- **Snapshots:** restaurant order items keep the name and price at the time of order.
