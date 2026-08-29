# Sample requirement — Conference Room Booking Service

Paste the block below into **New run → Requirement** after creating a workspace.
It is written the way a real stakeholder brief arrives — prose, some detail,
a few gaps — so every agent has something to do:

- **REQ** has ambiguities to surface as open questions (the *"unknowns"* list
  is deliberate).
- **HLS** has a real architecture choice (single service vs. split, sync vs.
  async notifications, how to enforce no‑double‑booking).
- **HLD / US** get 6–10 distinct stories with acceptance criteria.
- **LLD / TDD** get a genuine concurrency edge case (two people booking the
  same slot at the same instant) plus time‑window maths.
- **SCA / SEC** get an attack surface: IDOR on bookings, privilege escalation
  between the two roles, rate limiting, PII retention.

Recommended workspace settings: **Java, Spring Boot, PostgreSQL** · pipeline
mode **Full sequence** for the first run.

---

## Paste this as the requirement

```
We need a backend service for booking the shared conference rooms in our
office. Right now people book rooms in a spreadsheet and we constantly get
double-bookings and arguments. Replace the spreadsheet with a proper API.

Who uses it:
- Employees: browse rooms, see what's free, book a room for a time slot,
  see their own bookings, cancel their own bookings.
- Facilities admins: everything an employee can do, plus add/edit/remove
  rooms, cancel anyone's booking, and pull a utilisation report.

Rooms have a name, a building and floor, a capacity, and a list of equipment
(projector, whiteboard, video conferencing, etc.). Some rooms are
"restricted" and can only be booked by facilities admins or by employees on
an allow-list - we haven't decided how that list is managed yet.

Booking rules we know we want:
- A booking is for one room, a start time and an end time, on a single day.
- Minimum 15 minutes, maximum 4 hours. Start and end must be on 15-minute
  boundaries.
- You can book at most 14 days ahead. You cannot book in the past.
- No two confirmed bookings for the same room may overlap. This is the main
  thing the spreadsheet gets wrong, so it has to be watertight even if two
  people hit "book" for the same slot at the same moment.
- An employee may hold at most 3 upcoming bookings at once. Admins are not
  limited.
- Free cancellation up to 1 hour before the start time. Cancelling later is
  still allowed but should be flagged as "late cancellation" in the report.
- If nobody checks in within 15 minutes of the start time the booking is a
  "no-show". We want no-shows counted in the report. Whether a no-show frees
  the room automatically is something we're not sure about - suggest what's
  sensible.

Notifications: when a booking is created, changed or cancelled, send the
employee an email and, if we can, put it on their Outlook calendar. Assume
there is some corporate mail/calendar system with an API; you do not need to
integrate a real one, just design the seam so a real adapter can be dropped
in later. Notifications must never block or fail a booking - if the mail
system is down the booking still succeeds.

Reporting: facilities admins need a utilisation report for a date range
showing, per room: number of bookings, total booked hours, occupancy rate
against an 8-hour working day, count of late cancellations, count of
no-shows. CSV export is enough for v1; a UI can come later.

Auth: employees authenticate with their existing corporate SSO. The service
receives a signed token and must verify it before trusting the user identity
or role in it. Do not invent your own password store. Every state-changing
action must be attributable to a user in an audit log.

Non-functional:
- Expected load is small - a few hundred employees, maybe 2000 bookings a
  month - but the availability lookup is hit a lot (people refreshing the
  "what's free now" view). p95 for availability lookup under 300 ms.
- The service should be able to restart without losing data and without
  double-sending notifications for bookings that were already notified.
- Booking and cancellation actions should be rate-limited per user to stop a
  script hammering the API.
- Personal data in the system is just name, email and booking history.
  Booking history older than 12 months should be purge-able on request or on
  a schedule - decide which.
- All times are in the office's local timezone; we have one office. If we
  open a second office later, rooms in different timezones must not break the
  model, so keep that in mind even though it's out of scope now.

Out of scope for v1: a web/mobile UI, recurring bookings, room check-in
hardware, paid bookings, approval workflows for restricted rooms, and
anything to do with a second office.

Open things we haven't decided and want the analysis to call out:
- how the restricted-room allow-list is administered
- whether a no-show auto-frees the room
- purge-on-request vs purge-on-schedule for old booking history
- whether an admin cancelling someone's booking notifies that person
```

---

## What good agent output looks like

Use these as a quick check when reviewing each stage:

| Stage | You should see |
| --- | --- |
| **REQ** | Scope in/out tables, a constraints list, the four "open things" echoed back as explicit questions plus any it spotted itself, and deterministic acceptance criteria (no "should be fast" — an actual number). |
| **HLS** | A stack recommendation with reasons, a component sketch, an explicit decision on how overlap is prevented (DB constraint / locking / etc.), sync‑vs‑async notifications, and a risks section. |
| **HLD** | Containers and their interactions, the notification seam drawn as a port + adapter, a sequence diagram for "create booking" including the conflict path. |
| **US** | 6–10 INVEST stories, each with Given/When/Then, at least one edge‑case story for concurrent booking and one for late cancellation. |
| **TR** | Gherkin features covering the happy path, the overlap rejection, the 3‑booking limit, the 15‑minute boundary maths, and an unauthorised‑role attempt. |
| **LLD** | Class + method signatures, the booking entity with its time fields, the persistence‑level mechanism that makes overlap impossible, error types. |
| **TDD** | Compilable test classes matching the TR scenarios, including a test that fires two overlapping bookings and asserts exactly one wins. |
| **CODE** | Source files that build, controllers + service + repository, the SSO token verified before use, the notification call wrapped so its failure can't roll back the booking. |
| **SCA** | Findings on complexity, duplication, missing null checks, anything hard‑coded. |
| **SEC** | IDOR on `GET/DELETE /bookings/{id}`, employee → admin privilege escalation, missing rate limiting, PII in logs, token validation gaps — each mapped to CWE/OWASP with a fix. |
