# NOO Smart Mobile

Android UI starter for a fully local, offline NOO (New Outlet Opening) application.

## Current scope
- Jetpack Compose mobile shell
- Dashboard with monthly NOO chart layout
- NOO form screen
- Local records screen
- Settings screen
- Bottom navigation

## Important
This is the first UI design pass. The displayed chart values are illustrative and are not yet connected to a local database. Form controls and scan/signature actions are visual placeholders until local OCR, Room database, signature pad, and Excel/PDF generation are implemented.

## Build
Open the repository in Android Studio with JDK 17 and Android SDK 35, then run the app configuration.

## Offline direction
The finished app is intended to use Room and local files only. No backend or cloud account is required. OCR models must be available on-device for offline recognition.

## Company template
Place the supplied FORM NOO TERBARU.xlsx in app/src/main/assets/ in the next implementation step. Keep the original workbook unchanged and write generated NOO files to a separate output location.
