# Call Sync

An Android app that keeps **one file with all your call records** and updates it **every day**, and lets other phones view those calls through Google Sheets.

On first launch you choose what the phone is:

- **Host:** uploads this phone's calls every day (to a file and, optionally, a Google Sheet). Everything below "First run" describes the host.
- **Receiver:** shows the calls from the host's Google Sheet as a call log. Tap a call to open the phone app with the number filled in.

You can change the role later from the ⋮ menu.

- Reads your phone's call log (incoming, outgoing, missed, rejected and blocked calls).
- Writes everything to a single **Excel (.xlsx)**, **CSV** or **PDF** file. The same file is overwritten with the full history at each sync, so you always have one up-to-date file.
  - Excel: a `Calls` sheet with every call plus a `Daily Summary` sheet (totals per day, talk time).
  - PDF: calls grouped by day, each day headed by its totals.
- Saves the file into **any folder you choose** (e.g. `Download`, `Documents`, or a folder that a sync app copies to Google Drive or OneDrive).
- Optionally **uploads new calls to a Google Sheet** at every sync (see below).
- Keeps its own copy of every call, so the file keeps calls that Android has already removed from its own log (Android keeps only the last few hundred).
- Runs automatically once a day at a time you pick (default 23:50). You can also tap **Sync now** at any time.

Columns: `Date, Time, Day, Type, Number, Name, Duration, Duration (sec)`.

## Install

**Ready-made APK:** every push builds one in GitHub Actions. Open the repository's **Actions** tab, select the latest **Build APK** run and download `CallSync-debug-apk`. Unzip it, copy `app-debug.apk` to the phone and open it. Allow "Install unknown apps" when asked.

**Build yourself:** open the project in Android Studio and press Run, or:

```bash
./gradlew :app:assembleDebug      # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest  # unit tests
```

Requires Android 8.0 (API 26) or newer.

## First run

1. Tap **Allow call log access**. The first sync imports all calls still in the phone's log.
2. Choose a format: **Excel**, **CSV** or **PDF**.
3. Tap **Choose folder** and pick where the file should live (for example create `Documents/CallRecords`). If you skip this, the file stays inside the app and you can open it or send it with **Open** / **Share**.
4. Leave **Update automatically every day** on and pick the time.
5. Recommended: Settings → Apps → Call Sync → Battery → **Unrestricted**, so Android doesn't postpone the daily run.

## Optional: upload to Google Sheets

1. Create a new Google Sheet.
2. In the sheet, open **Extensions → Apps Script**, delete the sample code and paste [`apps-script/Code.gs`](apps-script/Code.gs).
3. **Deploy → New deployment →** type **Web app**. Set *Execute as*: **Me** and *Who has access*: **Anyone**. Deploy and authorize.
4. Copy the **Web app URL** (ends in `/exec`), paste it into the app under *Upload to Google Sheets* and tap **Save**.

Every sync appends the calls the sheet doesn't have yet to a `Call Records` tab. Calls already there are skipped, so each call appears exactly once. If an upload fails (e.g. no internet), the calls are sent at the next sync.

To keep other people from writing to your sheet, set `TOKEN` in the script to a secret word and add `?token=<word>` to the end of the URL you paste into the app.

## Receiver phones

1. Set up a host phone with the Google Sheets upload (above).
2. In the Google Sheet tap **Share**, set *General access* to **Anyone with the link** (Viewer) and **Copy link**.
3. On the receiver phone choose **Receiver**, paste the link and tap **Connect**.

The receiver shows the calls newest first, grouped by day with each day's totals. Search by name or number, filter by Missed / Incoming / Outgoing, and:

- **tap** a call (or its 📞 button) to open the phone app with the number filled in,
- **long-press** to copy the number or send an SMS,
- tap **Sync** or pull down to download new calls. It also syncs whenever the app is opened.

The last download is kept on the phone, so the list still opens without internet. Receivers don't need call log permission.

> Anyone who has the sheet's link can see the calls in it. Only share it with people you trust.

## Notes

- **Privacy:** call data stays on the phone. It only leaves the phone if you choose a cloud folder or set up the Google Sheets upload. The app has no analytics or servers of its own.
- **Google Play:** Google only allows the call log permission for apps such as default dialers, so this app is meant to be installed directly (sideloaded), not published on the Play Store.
- **Google Drive:** the Android folder picker can't keep writing to a Drive folder. Use the Google Sheets option, or choose a local folder that a sync app (Google Drive's backup, Autosync, FolderSync…) copies to the cloud.
- **Timing:** the daily run uses Android's WorkManager. It survives reboots, but Android may delay it a little when the battery is low or the phone is in Doze mode.

## Code layout

| Path | What it does |
| --- | --- |
| `data/CallLogReader.kt` | Reads the phone's call log |
| `data/CallDatabase.kt` | Local SQLite copy of every call (no duplicates) |
| `export/CsvExporter.kt`, `XlsxExporter.kt`, `PdfExporter.kt` | Write the file (no third-party libraries) |
| `sync/SyncManager.kt` | One sync: read → store → write file → copy to folder → Google Sheets |
| `sync/SyncWorker.kt`, `SyncScheduler.kt` | Daily background run |
| `sync/SheetsUploader.kt` + `apps-script/Code.gs` | Google Sheets upload |
| `remote/` | Receiver: reads the shared sheet (link parsing, CSV, offline copy) |
| `ui/MainActivity.kt`, `RolePickerScreen.kt` | Role choice (host / receiver) |
| `ui/HostScreen.kt` | Host screen |
| `ui/ReceiverScreen.kt`, `ReceiverViewModel.kt` | Receiver call log |
