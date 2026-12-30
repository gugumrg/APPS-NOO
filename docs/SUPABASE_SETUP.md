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
4. Create an Auth user for the administrator using Supabase Authentication.
5. Find that user's UUID in Authentication → Users.
6. In SQL Editor, grant admin role:
   ```sql
   update public.profiles
   set role = 'admin'
   where id = '<AUTH_USER_UUID>';
   ```

Do not expose a service-role or secret key in the Android app. The publishable key is safe to embed only when RLS policies are correctly configured.

## Important integration note

This migration establishes the cloud schema and access rules. It does not yet connect the Android application to Supabase. Android sync/auth wiring, migration of existing local records, full-length SHA-256 fingerprint generation, and build verification are separate implementation steps. Do not mark the app as cloud-connected until those steps are completed and tested.

## Sync contract for Android

- Generate and persist one UUID `client_id` per local outlet.
- Upsert by `(owner_user_id, client_id)`; retries must not create duplicate rows.
- Never upload raw NIK. Calculate SHA-256 over the normalized 16-digit NIK and send lowercase hex.
- Reject a submission without valid GPS coordinates and a sufficiently recent GPS capture.
- Store pending/last-synced metadata locally; sync only pending records.
- Treat server verification fields as authoritative. Sales users must not be able to approve records.
