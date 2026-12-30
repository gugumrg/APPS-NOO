# SRS NOO — Supabase setup

This repository keeps SQLite as the offline-first local database. Supabase is the online sync target; it is not a replacement for local storage.

## Current backend design

- Outlet records use a stable `client_id` UUID for idempotent sync across retries.
- GPS-only location: latitude, longitude, accuracy in meters, and capture timestamp.
- No store photos, image uploads, or Storage bucket are used.
- The cloud stores a full 64-character SHA-256 NIK fingerprint for cross-device duplicate checks. Raw NIK remains on the device and must not be sent to Supabase.
- RLS limits sales users to their own outlet records. Admin access is controlled by `profiles.role`.
- Audit logs and in-app notifications are represented as separate tables.
- The app must queue changes locally while offline and upload only changed records when online.

## Apply database schema

1. Open the SRS-NOO project in Supabase.
2. Open **SQL Editor** and create a new query.
3. Copy and run `supabase/migrations/001_srs_noo_schema.sql`.
4. Copy and run `supabase/migrations/002_security_notifications_and_blacklist.sql`.
5. Create an Auth user for the administrator using Supabase Authentication.
6. Find that user's UUID in Authentication → Users.
7. In SQL Editor, grant admin role:
   ```sql
   update public.profiles
   set role = 'admin'
   where id = '<AUTH_USER_UUID>';
   ```

Do not expose a service-role or secret key in the Android app. The publishable key is safe to embed only when RLS policies are correctly configured.


## Server-side safeguards in migration 002

- Sales users can only update their own Draft/rejected submissions and cannot set a record to `Disetujui` or `Ditolak` themselves.
- Every non-Draft submission is checked server-side for coordinates, GPS accuracy no worse than 100 m, and a capture time no older than 10 minutes (with a 1-minute clock-skew allowance).
- Outlet inserts/updates are audited automatically. Admins are notified when Sales submit an NOO; the owner is notified when an Admin approves or rejects it.
- `public.nik_blacklist` stores only 64-character lowercase SHA-256 fingerprints. Its table is not readable by mobile clients; a server trigger blocks matching hashes before an outlet is accepted.

**Important:** the new blacklist table starts empty. It must be populated with full SHA-256 fingerprints derived from every NIK in the current ALL CUST master before cross-device blocking against that historical master is complete. Do not upload the spreadsheet or raw NIK values to Supabase. The old compact Android seed contains only 8-character legacy fingerprints and cannot be converted into full SHA-256 values without the original NIK source. When the original workbook is available, generate a file containing only the 64-character hashes and import those hashes into `public.nik_blacklist` through a trusted SQL/admin process.

## Android app integration

The current feature branch contains:
- Supabase email/password sign-in and profile-role validation (`sales` / `admin`).
- Encrypted refresh/access-token storage using Android Keystore AES-GCM.
- Manual offline-first sync from local SQLite using stable `client_id` UUIDs and PostgREST upsert.
- Upload of the NIK SHA-256 fingerprint only; raw NIK is not included in the cloud payload.
- Admin outlet list/map, approval/rejection actions, and notification inbox.
- Local status refresh from the server snapshot.

The app still requires a successful CI build, a live Supabase integration test with the user's project, and on-device GPS/permission testing before release. The Android settings screen requires the project's HTTPS URL and publishable key. Never use a service-role/secret key in the app.

The Android client sends the fields in SupabaseClient.kt; keep the SQL schema column names aligned with that payload.

## Sync contract for Android

- Generate and persist one UUID `client_id` per local outlet.
- Upsert by `(owner_user_id, client_id)`; retries must not create duplicate rows.
- Never upload raw NIK. Calculate SHA-256 over the normalized 16-digit NIK and send lowercase hex.
- Reject a submission without valid GPS coordinates and a sufficiently recent GPS capture.
- Store pending/last-synced metadata locally; sync only pending records.
- Treat server verification fields as authoritative. Sales users must not be able to approve records.
