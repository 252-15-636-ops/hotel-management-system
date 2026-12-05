# Changelog

Written for: developers and the course instructor, to see what changed and when.

## Unreleased

### Fixed
- Staff admin pages: the content area now uses the full width beside the sidebar (`.top.admin ~ main` sets `width: auto; min-width: 0; margin-right: 0`). Pages no longer overflow the screen or leave a blank strip on the right. Checked at 1150px and 1920px on /admin, /admin/users, /admin/rooms, /admin/reservations, /admin/payments and /admin/room-types: no horizontal scrollbar, same right edge on every page.
- Filter buttons no longer stretch across the form (`.filters .field .btn` sets `width: auto`).

## Staff portal polish, charts, room details, roles and users

- Design system, sidebar layout, breadcrumbs and footer.
- Money charts and payment filters with CSV export; hotel time zone for all dates.
- Room list search and filters, room detail page with a 60-day calendar.
- Roles and permissions held in the database; role and user management with audit log; forced password change.
- 20 items per page on lists, reservations CSV export, friendly 403 and 404 pages, accessibility basics.
- See `docs/WEB-ROLE-DASHBOARDS.md` for details.
