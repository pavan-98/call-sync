<img src="docs/screenshots/0-icon.png" width="96" align="right" alt="Call Sync icon">

# Call Sync

[![Build APK](https://github.com/pavan-98/call-sync/actions/workflows/build.yml/badge.svg)](https://github.com/pavan-98/call-sync/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/pavan-98/call-sync)](https://github.com/pavan-98/call-sync/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Call Sync is an Android app that keeps a record of your phone calls and text messages and shares it through Google Sheets.

- A **host** phone reads its call log through the day (every 15 minutes to once a day, and right after each call). It keeps **one Excel, CSV or PDF file** with every call, and can **upload new calls to a Google Sheet**. If you allow it, it also uploads its **text messages (SMS)** within seconds of each one, and records **WhatsApp calls**.
- A **receiver** phone opens that Google Sheet and shows the calls as a **call log** and the texts as a **message list**, and **notifies you about new missed calls and messages**. Tap a call to dial, swipe right to call, swipe left to message.
- A receiver can follow **up to 3 host phones** and shows their calls together, or one phone at a time. Each host can have its own sheet, or several hosts can **share one sheet**.

```
 Host phone                         Google Sheet                     Receiver phone(s)
 ───────────                        ────────────                     ─────────────────
 reads call log after      ──────►  "Call Records" tab  ──────────►  call log list
 each call + on a schedule          (one row per call,               search, date & type filters,
 keeps CallRecords.xlsx/csv/pdf     no duplicates)                   missed-call notifications,
 in a folder you choose                                              swipe to call / message
 reads text messages       ──────►  "Messages" tab      ──────────►  message list
 as they arrive (optional)          (one row per SMS)                new-message notifications
```

You can use just the host (to keep a file) or host + receivers. The first time you open the app, a short welcome screen explains the setup; the full guide is in **Settings → Google Sheets setup** and in [docs/google-sheets-setup.md](docs/google-sheets-setup.md).

### Screenshots

| Receiver call log | Swipe right to call | Message options | Contact history |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/3-receiver-call-log.png" width="200" alt="Receiver call log"> | <img src="docs/screenshots/4-swipe-to-call.png" width="200" alt="Swipe right to call"> | <img src="docs/screenshots/5-message-options.png" width="200" alt="Message options with quick texts"> | <img src="docs/screenshots/6-contact-history.png" width="200" alt="Contact history"> |
| **Host** | **Choose a role** | **Settings** | **About** |
| <img src="docs/screenshots/2-host.png" width="200" alt="Host screen"> | <img src="docs/screenshots/1-role-picker.png" width="200" alt="Role picker"> | <img src="docs/screenshots/7-settings.png" width="200" alt="Settings"> | <img src="docs/screenshots/8-about.png" width="200" alt="About"> |
| **Date filter** | **What's new** | **One phone's calls** | **Material 3 Expressive** |
| <img src="docs/screenshots/10-date-filter.png" width="200" alt="Date filter"> | <img src="docs/screenshots/9-whats-new.png" width="200" alt="What's new"> | <img src="docs/screenshots/11-phone-filter.png" width="200" alt="Call log showing one phone's calls"> | <img src="docs/screenshots/12-expressive.png" width="200" alt="Call log in Material 3 Expressive style"> |
| **Text messages** | **Welcome** | **Google Sheets setup** | **WhatsApp calls** |
| <img src="docs/screenshots/13-messages.png" width="200" alt="Text messages on a receiver"> | <img src="docs/screenshots/14-welcome.png" width="200" alt="Welcome screen"> | <img src="docs/screenshots/15-setup-guide.png" width="200" alt="Google Sheets setup guide"> | <img src="docs/screenshots/16-whatsapp-calls.png" width="200" alt="WhatsApp calls on a receiver"> |

<sub>Screenshots use made-up demo data.</sub>

---

## Contents

1. [Install the app](#1-install-the-app)
2. [Set up the host phone](#2-set-up-the-host-phone)
3. [Connect the host to Google Sheets](#3-connect-the-host-to-google-sheets)
4. [Set up a receiver phone](#4-set-up-a-receiver-phone)
5. [Using the receiver](#5-using-the-receiver)
6. [Settings, About and updates](#6-settings-about-and-updates)
7. [The file and the sheet](#7-the-file-and-the-sheet)
8. [Troubleshooting](#8-troubleshooting)
9. [Privacy and security](#9-privacy-and-security)
10. [Releases](#10-releases)
11. [Building from source](#11-building-from-source)
12. [License](#12-license)

---

## 1. Install the app

The app isn't on the Play Store. Google only gives call log access to apps such as the default phone app, so you install the APK file directly.

1. On the phone, open the [latest release](https://github.com/pavan-98/call-sync/releases/latest) and download `CallSync-x.y.z.apk`.
2. Open the downloaded file. When Android asks, allow your browser or file manager to **Install unknown apps**, then tap **Install**.
3. Play Protect may warn about an unknown app. Tap **More details → Install anyway**.

Requires **Android 8.0 or newer**.

**Updating:** Call Sync tells you when a new version is out and installs it for you (see [Updates](#updates)). You can also download the newer APK from Releases and install it over the old one. Settings and data are kept either way.

> **Coming from an early test APK (sent before releases existed)?** Those were signed with a temporary key, so Android won't update them with a release. Uninstall Call Sync once and then install the release. On the host phone, tap **Sync now** before you uninstall so the Google Sheet is up to date. See [Moving from test builds](#104-moving-from-test-builds).

When you open the app the first time it asks **how this phone will be used**: **Host** or **Receiver**. You can change this later in **⚙️ Settings → Phone role**.

---

## 2. Set up the host phone

The host is the phone whose calls you want to record.

1. Open Call Sync and choose **Host**.
2. Tap **Allow call log access** and allow it. The app immediately imports every call still in the phone's call log.
   - Call Sync then asks **"Also sync text messages?"**. Tap **Yes, sync messages** and allow *SMS* to upload texts too, or **No, only calls**. You can change this later with the **Text messages** switch on the host screen.
3. **File → Format:** choose **Excel**, **CSV** or **PDF**, and optionally change the **file name** (default `CallRecords`). Tick **Include text messages** to put the texts in the file as well (Android asks for the SMS permission if needed).
4. **File → Choose folder:** pick where the file should be saved, e.g. create `Documents/CallRecords`. The same file in that folder is overwritten with the full history at every sync.
   - If you skip this, the file is kept inside the app. Use **Open** or **Share** to get it.
5. **Automatic updates:** leave **Update automatically** on.
   - **How often:** every 15 minutes, every 30 minutes (default), every hour, or once a day at a time you choose.
   - **Also right after each call** (on by default): new calls reach the Google Sheet within about two minutes of hanging up.
   - Checks that find no new calls finish quickly and don't rewrite the file.
6. Optional: [connect Google Sheets](#3-connect-the-host-to-google-sheets) so receivers can see the calls.
7. **Make sure Android lets it run in the background** (important):
   - Settings → Apps → **Call Sync** → **Battery** → **Unrestricted**.
   - **Xiaomi / Redmi / POCO:** also turn on **Autostart** for Call Sync, and set Battery saver → **No restrictions**.
   - **Samsung:** Settings → Battery → Background usage limits → remove Call Sync from *Sleeping apps* and add it to **Never sleeping apps**.
   - **Oppo / Vivo / Realme / OnePlus:** allow **Auto launch** / **Background activity** for Call Sync.

The **Status** card shows how many calls are stored, how the last sync went and when it updates automatically. **Sync now** runs a sync at any time.

**Text messages** are uploaded within a few seconds of arriving or being sent (Android tells Call Sync about each new SMS), as well as at every sync. Both received and sent SMS are included, one-time codes too. MMS and chat apps (WhatsApp, RCS chats) are not.

**WhatsApp calls** (optional): turn on **Record WhatsApp calls** on the host screen, then tap **Allow notification access** and switch Call Sync on.

- If Android says *"Restricted setting"* (Android 13 and later, for apps installed from a file): tap **App info**, then **⋮** at the top → **Allow restricted settings**, and try again.
- WhatsApp shows only the name of a saved contact. Tap **Allow contacts** to add the number too. Without it, the number is only known for people who have phone calls in the log.
- WhatsApp keeps its call history to itself, so Call Sync reads the notification WhatsApp shows during a call. That means:
  - Only calls made after you turned it on are recorded, with WhatsApp or WhatsApp Business.
  - The length can be a few seconds off. A call you declined, or answered on another device, shows as *Missed*.
  - Calls missed while the phone was offline are recorded one by one only if WhatsApp announces them one by one, not as *"3 missed calls"*.
- If your sheet was set up before version 1.7.0, [update its script](#37-updating-a-sheet-made-with-an-older-version). Until then the calls wait on the phone.

**Why the host keeps its own copy:** Android only keeps the most recent few hundred calls in its call log. Call Sync stores every call it has seen, so the file and the sheet keep calls that Android has already deleted.

---

## 3. Connect the host to Google Sheets

This is a one-time setup. Do it on a **computer**, because the Apps Script editor is hard to use on a phone. The same steps are in the app (**Settings → Google Sheets setup**, with **Copy script** and **Share script** buttons) and in [docs/google-sheets-setup.md](docs/google-sheets-setup.md).

### 3.1 Create the sheet and add the script

1. Go to [sheets.google.com](https://sheets.google.com) and create a **Blank** spreadsheet. Give it a name, e.g. *Call Records*.
2. In the sheet open **Extensions → Apps Script**.
3. Delete the sample code (`function myFunction() {}`).
4. Paste the whole script: [`apps-script/Code.gs`](apps-script/Code.gs). It is also attached to every release as `CallSync-GoogleSheets-Script.txt`.
5. Click **Save** 💾.

### 3.2 Publish it as a web app

1. Click **Deploy → New deployment**.
2. Click the ⚙️ next to *Select type* and choose **Web app**.
3. Set **Execute as: Me** and **Who has access: Anyone**.
   - It must be **Anyone**. With anything else the app gets a Google sign-in page instead of the sheet.
4. Click **Deploy**, then **Authorize access** and choose your Google account.
5. Google shows **"Google hasn't verified this app"**. That's expected, because it's your own script. Click **Advanced → Go to *(project name)* (unsafe) → Allow**.
6. Copy the **Web app URL**. It looks like `https://script.google.com/macros/s/AKfy…/exec`.

### 3.3 Paste it into the app

1. On the host phone, under **Upload to Google Sheets (optional)**, paste the URL and tap **Save**.
2. Under **This phone's name**, give the phone a name (e.g. *Shop*; the default is the phone's model) and tap **Save name**. It is written next to every call and message, and receivers show the phone under it. You can rename it at any time; nothing else changes.
3. The app syncs straight away. A tab called **Call Records** appears in your sheet with all calls, and a **Messages** tab once text messages are on.

From then on every sync adds only the rows the sheet doesn't have yet. Each row has an **ID** and the **Phone ID** of the phone that sent it, so nothing is added twice, even if the app re-sends it. If the phone is offline, the calls are sent at the next sync.

The **Phone ID** (shown under the name, with **Copy** and **Change**) stays the same when you rename the phone, reinstall Call Sync or clear its data. Moving to a **new phone**? Tap **Change** on the new phone and paste the old phone's ID from the sheet's *Phone ID* column, so receivers keep showing one phone.

### 3.4 One sheet for several phones (optional)

Paste the **same** `/exec` URL into every host phone that should use the sheet, and give each phone its own name. Every row says which phone it came from (*Phone* and *Phone ID* columns), and receivers show each phone separately, in its own colour. You can also keep giving each host its own sheet: both ways work, and a receiver can mix them (up to 3 phones in all).

### 3.5 Optional: protect the sheet with a token

Anyone who knows the `/exec` URL could add rows to your sheet. To prevent that:

1. In the script change `const TOKEN = '';` to a secret word, e.g. `const TOKEN = 'mango42';` and save.
2. **Deploy → Manage deployments →** ✏️ **→ Version: New version → Deploy**. The URL stays the same.
3. In the app, add `?token=mango42` to the end of the URL (`…/exec?token=mango42`) and tap **Save**.

### 3.6 Changing the script later

Edits to the script only take effect after **Deploy → Manage deployments → ✏️ → Version: New version → Deploy**. Creating a *new deployment* instead gives a new URL, which you'd have to paste into the app again.

### 3.7 Updating a sheet made with an older version

Sheets made before 1.6.0 use the old script (calls only, one phone). They keep working: the app sends them calls as before, and says *"update the script to also upload messages"* when messages are on. Sheets made before 1.7.0 have version 2, which stores everything but WhatsApp calls. To upgrade the **same** sheet, with the same URL and nothing lost:

1. Open the sheet → **Extensions → Apps Script**, delete the old code and paste the new [`Code.gs`](apps-script/Code.gs). Set the same `TOKEN` again if you had one. **Save**.
2. Optional: pick **setup** in the function list and click **Run**. It adds the missing columns (*Phone*, *Phone ID*, *App*) and the *Messages* tab (the next upload does this anyway). After that the sheet also has a **Call Sync → Set up / upgrade this sheet** menu.
3. **Deploy → Manage deployments → ✏️ → Version: New version → Deploy**.

On its next sync the host notices the new script. Coming from the first script, it sends its calls once more; the script marks the rows it already has as that phone's instead of adding them twice. The old script is kept in the repository as [`Code-v1.gs`](apps-script/Code-v1.gs).

---

## 4. Set up a receiver phone

A receiver shows the host's calls. It does **not** need call log permission.

1. **Share the sheet** (on the computer or in the Google Sheets app, by the sheet's owner):
   - Click **Share**.
   - Under **General access** choose **Anyone with the link**, role **Viewer**.
   - Click **Copy link**. It looks like `https://docs.google.com/spreadsheets/d/1AbC…/edit?usp=sharing`.
2. Send that link to the receiver phone (WhatsApp, email…).
3. On the receiver phone open Call Sync and choose **Receiver**.
4. Paste the link (or tap **Paste**) and tap **Connect**.

The app finds the **Call Records** tab by itself, even if the sheet has other (empty) tabs.

5. On Android 13 and later, allow **notifications** when asked, to hear about new missed calls (see [Notifications](#notifications)).

> Use the **share link** (`docs.google.com/spreadsheets/…`) here, not the script's `/exec` URL. The `/exec` URL is only for the host.

### 4.1 Follow more phones (up to 3)

When several hosts share **one** sheet ([3.4](#34-one-sheet-for-several-phones-optional)), connecting that sheet is enough: the receiver finds the phones in it by itself, and each gets its own name and colour (rename or recolour them in **Settings → Phones**).

**Names:** a phone is shown under the name set on the host, and follows it when the host is renamed. A name you type on the receiver (**Settings → Phones →** the phone **→ Name**) is kept instead; clear it to go back to the host's name.

**One phone, shown once:** if a phone uploaded under two Phone IDs (Call Sync reinstalled before 1.6.1, a second copy of the app, or rows from before the sheet recorded phones), the receiver sees that those rows have the same calls and shows them as one phone, with each call once. The phone's page lists them under **Also includes**; tap it to **show them separately** if they really are another phone.

When each host has **its own** sheet, add each one:

1. Share each host's sheet as above and send the links to the receiver phone.
2. On the receiver open **⚙️ Settings → Phones → Add phone**.
3. Paste the link, optionally give the phone a name (e.g. *Shop* or *Home*; otherwise *Phone 2*, *Phone 3*), and tap **Connect**.

The first sheet you connected is *Phone 1*; rename it in **Settings → Phones → Phone 1 → Name**. Adding the same sheet twice isn't possible. A receiver shows up to 3 phones in all, whether they share a sheet or not.

---

## 5. Using the receiver

- **The list:** newest calls first, grouped by day (*Today*, *Yesterday*, *Wed, 2 Dec*…). Each day shows its number of calls, missed calls and talk time.
  - Green ↙ = incoming, blue ↗ = outgoing, red bent arrow = missed, ⊘ = rejected/blocked.
- **Call someone:** tap the call (or its 📞 button). Your phone app opens with the number filled in; press call. To skip that step, turn on **Settings → Call directly** and the call starts straight away.
- **Swipe right → call** (green), **swipe left → message** (blue). The row springs back after the action. You can turn swipes off or choose what swipe-left does in Settings.
- **Message options:** swipe left or long-press a call to get:
  - **Call**, **SMS**, **WhatsApp**, **Add to contacts**, **Copy** and **Share** the number, and **History**.
  - **Quick texts:** ready-made messages such as *"Sorry, I missed your call. I'll call you back soon."* Pick *Send with SMS* or *Send with WhatsApp*, tap a message, and it opens ready to send. Edit the list in **Settings → Quick texts**.
- **Contact history:** tap the round icon on the left of a call to see every call with that person (however the number was written), with totals for calls, incoming, outgoing, missed and talk time. With several phones it includes the calls on every phone and shows how many were on each.
- **WhatsApp calls** say *WhatsApp* or *WhatsApp video* next to the type. Once the sheet has any, a **WhatsApp** button next to the type filters lists only those. Tapping one calls the number with your phone app; long-press for WhatsApp. If only the name is known, there is nothing to dial.
- **Search:** type part of a name or number.
- **Filter by type:** *All*, *Missed*, *Incoming*, *Outgoing*.
- **Filter by date:** tap **📅 Date** for *Today*, *Yesterday*, *Last 7 days*, *Last 30 days* or *This month*, or **Pick dates…** to choose one day or a range in a calendar. Tap **✕** on the chip to show every date again. Date, type and search work together.
- **More than one phone:** each call shows the name of the phone it came from, in that phone's colour. Tap **All phones** or a phone's name at the top of the list to see only that phone's calls; the search, date and type filters work with it. Choose which one the call log opens on in **Settings → Open the call log on**.
- **Text messages:** when the sheet has a *Messages* tab, **Calls | Messages** buttons appear at the top. The message list has search, phone chips and *All / Received / Sent*, grouped by day. Tap a message to see that person's history, long-press for call / SMS / WhatsApp options. Contact history shows calls and messages together.
- **Get new calls:** tap **Sync** at the top, or pull the list down. The app also syncs by itself when you open it (you can turn this off in Settings).
- **Offline:** the last downloaded list is kept, so it opens without internet.
- **Change a phone's sheet, name or colour, or remove it:** ⚙️ **Settings → Phones →** tap the phone.

> **WhatsApp** needs numbers in international format. Numbers without a `+` code get your country code, which Call Sync takes from the SIM (e.g. `+91`). Change it in **Settings → Country code for WhatsApp**.

New calls appear on receivers after the host has uploaded them: shortly after each call, and on the host's schedule (see [step 2](#2-set-up-the-host-phone)). While the receiver app is open it checks the sheet every minute, so new messages show up within about a minute.

### Notifications

The receiver checks the sheet in the background (every 15 minutes by default) and shows a notification for new **missed calls**, e.g. *"Missed call · Priya Nair"* with a **Call back** button, or *"3 missed calls"* with the list. Tapping it opens that person's calls (or the call log). Opening the call log clears it. When you follow more than one phone, the notification also says which phone the call was on, e.g. *"Today, 15:05 · Shop"*.

**New text messages** are announced too (*"Priya Nair"* with the message, or *"3 new messages"*, with a **Reply** button). They're on by default; turn them off in **⚙️ Settings → New-message notifications**. Android lets a background check run at most every 15 minutes, so with the app closed a message can take up to that long to be announced.

Choose **Missed calls**, **All new calls** or **Off**, and how often to check, in **⚙️ Settings → New-call notifications**. Each check downloads only the last few days of the sheet, so it uses very little data (about 8 KB instead of the whole sheet; the whole sheet is downloaded once a day to pick up any edits).

---

## 6. Settings, About and updates

Open **⚙️ Settings** from the top of the main screen.

| Setting | What it does |
| --- | --- |
| **Phone role** | Switch between Host and Receiver. |
| **Theme** | System default, Light or Dark. |
| **Style** | **Material 3** (default) or **Material 3 Expressive**: pill-shaped search and filters, rounded-square call icons, rounder cards and dialogs, bolder titles and springier screen transitions. |
| **Phones** *(receiver)* | The host phones you follow, with their number of calls. Tap one to change its **name**, **colour** or **Google Sheet link**, or to **remove** it (its link and downloaded calls are removed from this phone; the sheet isn't changed). **Add phone** follows another phone, up to 3. |
| **Open the call log on** *(receiver, 2+ phones)* | **All phones** (default) or one phone. You can still switch at the top of the call log. |
| **Sync when the app opens** *(receiver)* | Download new calls every time you open the app. |
| **New-call notifications** *(receiver)* | Missed calls, All new calls or Off. If Android blocks notifications, an **Allow notifications** row appears. |
| **New-message notifications** *(receiver)* | On (default) or off. |
| **Check for new calls and messages** *(receiver)* | Every 15 minutes, 30 minutes or hour, in the background. |
| **Call directly** *(receiver)* | Off: tapping a call opens the phone app with the number filled in. On: the call starts straight away. Android asks for the *phone calls* permission the first time; if you refuse, calls keep opening the phone app. |
| **Swipe actions / Swipe left** *(receiver)* | Turn swipes on or off; swipe-left shows message options, opens SMS, or opens WhatsApp. |
| **Country code for WhatsApp** *(receiver)* | Added to numbers without a `+` code. |
| **Quick texts** *(receiver)* | Add, edit, delete or reset the ready-made messages. |
| **Google Sheets setup** | The step-by-step guide, with buttons to copy or share the script. |
| **Check for updates automatically** | Look for a new version when the app opens. |
| **Check for updates now** | Look right away. |
| **Save diagnostic log** | Checks this phone and saves a log to **Downloads** to share when calls don't arrive ([more](#diagnostic-log)). |

The host's own options (format, folder, how often it updates, text messages, Google Sheets URL, phone name) stay on its main screen.

**About** shows the version, **What's new** (the changes in every version, read inside the app), the privacy summary, the license and the open-source libraries used. Only **Source code** and **Report a problem** open GitHub in your browser, and only when you tap them.

### Updates

When a new release is published, Call Sync shows **"Update available"** at the top of the main screen (checked when the app opens; at most one quick request to GitHub).

1. Tap the banner to read what's new, then tap **Update**.
2. The first time, Android asks you to allow Call Sync to **install unknown apps**. Allow it, go back, and tap **Update** again.
3. The new version downloads and Android's installer opens. Tap **Update**. Your settings and data are kept.

Development builds ("Call Sync (dev)") don't update themselves.

---

## 7. The file and the sheet

**Columns** (file and sheet): `Date, Time, Day, Type, Number, Name, Duration, Duration (sec), App`. *App* is *WhatsApp* or *WhatsApp video*, and empty for phone calls. The sheet also has `ID`, `Phone` and `Phone ID` columns, before *App*.

**Text messages** (sheet tab *Messages*, and the file if **Include text messages** is ticked): `Date, Time, Day, Type, Number, Name, Message`. *Type* is Received or Sent; *Name* is taken from calls with the same number. The sheet adds `ID`, `Phone` and `Phone ID`.

Columns are found by their header name, so you can add your own columns at the end of a tab, or move columns around, without breaking the app.

| Format | What you get |
| --- | --- |
| **Excel (.xlsx)** | Sheet **Calls** with every call (newest first, header frozen, filters on) and sheet **Daily Summary** with per-day totals: calls, incoming, outgoing, missed, rejected, talk time. With messages, a third sheet **Messages**. |
| **CSV** | One table with every call; with messages, an empty line and a second table with the messages. Opens in Excel, Google Sheets, LibreOffice. |
| **PDF** | A4 report: calls grouped by day, each day headed by its totals; missed calls in red. With messages, a *Text messages* section grouped by day; sent messages in blue. |

- **Type** is one of Incoming, Outgoing, Missed, Rejected, Blocked, Voicemail, Answered elsewhere.
- **Name** is the contact name the phone showed for the call, if any.
- **Date/Time** are the host phone's local time. Receivers show them exactly as recorded.
- **Google Drive folders:** Android's folder picker can't keep writing to a Drive folder. Use the Google Sheets upload, or save into a local folder that a sync app (Google Drive backup, Autosync, FolderSync…) copies to the cloud.

---

## 8. Troubleshooting

| Problem | What to do |
| --- | --- |
| Host: *"Call log permission not granted"* | Open the app and tap **Allow call log access**, or Settings → Apps → Call Sync → Permissions → Call logs → Allow. |
| Host: automatic updates don't happen, or come late | Set battery to **Unrestricted** and follow the phone-brand tips in [step 2](#2-set-up-the-host-phone). Android may still run it a little late. |
| Host: *"could not save to folder … choose the folder again"* | The folder was deleted or access was lost. Tap **Change folder** and pick it again. |
| Host: *"Unexpected reply from Google. Deploy the script with access set to Anyone"* | Redeploy the script with **Who has access: Anyone** (3.2). |
| Host: *"wrong token"* | The `?token=` in the app doesn't match `TOKEN` in the script (3.5). |
| Host: *"update the script to also upload messages"* | The sheet still has the old script. Paste the new one into it ([3.7](#37-updating-a-sheet-made-with-an-older-version)). Calls keep uploading in the meantime. |
| Host: *"text messages not allowed"* | Android's SMS permission was refused. Turn the **Text messages** switch off and on again, or Settings → Apps → Call Sync → Permissions → SMS → Allow. |
| Host: WhatsApp calls aren't recorded | On the host screen, check that **Record WhatsApp calls** is on and doesn't ask for notification access. Set battery usage to **Unrestricted**, and check that WhatsApp's own call notifications aren't turned off. If a call is still missing or wrong, save a [diagnostic log](#diagnostic-log) right after one. |
| Host: *"… WhatsApp calls waiting: update the Google Sheets script"* | The sheet's script is older than version 3. Paste the new one into it ([3.7](#37-updating-a-sheet-made-with-an-older-version)). |
| Host: *"Google Sheets upload failed … will retry"* | Usually no internet. Calls are sent at the next sync. |
| Host: script changes have no effect | Deploy a **new version** of the existing deployment (3.6). |
| Receiver: *"Google didn't share this sheet…"* | In the sheet: **Share → General access → Anyone with the link (Viewer)**. |
| Receiver: *"Sheet not found. Check the link."* | The link is wrong or the sheet was deleted. Copy the link again. |
| Receiver: *"That isn't a Google Sheets link"* | Paste the `docs.google.com/spreadsheets/…` link, not the `/exec` URL. |
| Receiver: *"This sheet is already added as …"* | That sheet is already one of your phones. If several hosts share it, they are all shown from that one entry. |
| Receiver: the same phone is shown twice | Update the receiver to 1.6.1 or later: it shows them as one. If they still show twice, the two have no calls in common (e.g. a new phone): on the new host phone tap **Change** next to *Phone ID* and paste the old phone's ID from the sheet. |
| Receiver: no **Messages** button | The sheet has no *Messages* tab yet: update its script (3.7) and turn on **Text messages** on the host. The receiver looks for the tab again every hour, or when you tap **Sync**. |
| Receiver: *"You can follow up to 3 phones"* | Remove a phone in **Settings → Phones** first. |
| Receiver: one phone's calls are missing, with *"Shop: …"* above the list | Only that phone's sheet couldn't be downloaded (the message says why); the other phones are up to date. |
| Receiver: *"doesn't look like a Call Sync sheet"* | The sheet has no **Call Records** tab with a *Number* column yet. Let the host sync first. |
| Receiver: new calls don't show | The host hasn't uploaded since those calls. Check **Automatic updates** on the host (and its battery setting), or tap **Sync now** on the host, then **Sync** on the receiver. |
| Receiver: no missed-call notifications | Check **⚙️ Settings → New-call notifications** isn't *Off* and that notifications are allowed. Set battery usage for Call Sync to **Unrestricted** on the receiver too. Only calls from today and yesterday are announced. |
| Receiver: *"Set your country code in Settings to use WhatsApp"* | The number has no `+` code and no country code is set. Set it in **Settings → Country code for WhatsApp**. |
| Receiver: WhatsApp opens the wrong person or says the number isn't on WhatsApp | Check the country code in Settings, or that the contact uses WhatsApp on that number. |
| Update: *"Allow Call Sync to install updates…"* | Allow **Install unknown apps** for Call Sync on the screen that opens, go back and tap **Update** again. |
| Update: *"Couldn't check for updates"* | No internet, or GitHub is busy. Try again later. |
| *"App not installed"* when updating | The installed app was signed with a different key (e.g. an early test build). Uninstall it once, then install the release. |
| Everything looks fine, but calls or messages don't arrive | Save a [diagnostic log](#diagnostic-log) on the host **and** on the receiver. |

### Diagnostic log

For when the host says it is syncing, no error shows, and still nothing arrives on the receiver.

1. On the **host**, open **⚙️ Settings → Save diagnostic log**. Call Sync checks the connection and saves `CallSync-log-host-….txt` to **Downloads**. (Android 8 and 9 ask for storage access first.)
2. Do the same on the **receiver** (`CallSync-log-receiver-….txt`).
3. Tap **Share**, or send both files from Downloads.

The file starts with **What looks wrong**, which is also shown on the screen. It finds, for example:

- no script URL on the host, a wrong one, or a script that doesn't answer;
- calls still waiting to be uploaded, or fewer rows in the sheet than the host has uploaded;
- Android holding back or restricting the background work;
- a call dated in the future (the phone's clock was wrong once), which makes Call Sync 1.6.1 and older skip new calls;
- calls that are in the sheet but didn't reach the receiver.

To check that both phones use the **same sheet**, compare the code after *sheet* in the two logs (e.g. `#1a2b3c4d`). The host's log only has it with the current script ([3.7](#37-updating-a-sheet-made-with-an-older-version)).

After that come the state of the phone and the log itself: every sync, upload, download, background run and crash. The newest 1–2 MB are kept inside the app. Phone numbers, names, message texts, links and tokens are left out, and nothing is sent unless you share the file.

---

## 9. Privacy and security

- **Your data stays with you.** Call data only goes to the folder you choose and to **your own** Google Sheet. The app has no servers, analytics or ads.
- **The sheet's share link is like a password.** Anyone who has it can see every number and name in the sheet, and every text message (including one-time codes from banks and apps) if messages are on. Only share it with people you trust. To revoke access, change *General access* back to **Restricted** (receivers then stop updating) or make a new sheet.
- **The script URL** lets anyone who has it add rows. Use a [token](#35-optional-protect-the-sheet-with-a-token) if that matters to you.
- **On the phone:** the app's database and settings are private to the app and excluded from Android backups.
- **The diagnostic log** stays on the phone until you save and share it, and leaves out numbers, names, message texts and links. It does include the phone's model, Android version, Phone ID, and the times and counts of calls.
- **Permissions:** hosts need *call logs*, and *SMS* (read and receive) only if you turn on text messages or include them in the file. **Record WhatsApp calls** needs *notification access*, which lets an app see every notification: Call Sync looks at WhatsApp's call notifications only, and does nothing with it while the switch is off. *Contacts* is optional, only to find the number of a WhatsApp caller. Receivers use *notifications* for new-call alerts, and *phone calls* only if you turn on **Call directly**. On Android 8 and 9, saving the diagnostic log to Downloads needs *storage*. Nothing else.
- **Network:** besides your Google Sheet, the only connection is the update check to GitHub (`api.github.com`), which sends nothing about you or your calls. Turn it off in Settings if you like.

---

## 10. Releases

Releases are built by GitHub Actions. Each release is a GitHub Release containing a **signed APK** (`CallSync-x.y.z.apk`) and the Google Sheets script. Its notes come from that version's section in [`CHANGELOG.md`](CHANGELOG.md), and the app shows the same notes in its update dialog.

### 10.1 One-time setup: create the signing key

Android only installs an update if it is signed with the **same key** as the installed app, so every release must use one permanent key. You create it once and store it as GitHub secrets.

**On your computer** (needs Java or Android Studio, which include `keytool`):

**macOS / Linux / Git Bash on Windows:** from the repository folder, run

```bash
./scripts/create-signing-key.sh
```

It asks for a password and creates `callsync-release.jks` (the key) and `callsync-release.jks.base64.txt` (the same key as text, for GitHub).

**Windows PowerShell:**

```powershell
keytool -genkeypair -keystore callsync-release.jks -storetype PKCS12 -alias callsync -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Call Sync"
[Convert]::ToBase64String([IO.File]::ReadAllBytes("callsync-release.jks")) | Set-Content -NoNewline callsync-release.jks.base64.txt
```

(`keytool` asks for a password; use the same one when it asks for the key password.)

**Then add two secrets on GitHub:** repository → **Settings → Secrets and variables → Actions → New repository secret**:

| Name | Value |
| --- | --- |
| `KEYSTORE_BASE64` | the entire contents of `callsync-release.jks.base64.txt` |
| `KEYSTORE_PASSWORD` | the password you chose |

Optional, only if you made your own key with another alias or a different key password: `KEY_ALIAS` (default `callsync`) and `KEY_PASSWORD` (default: same as `KEYSTORE_PASSWORD`).

Finally delete `callsync-release.jks.base64.txt`. **Keep `callsync-release.jks` and its password safe**, e.g. in a password manager. If they're lost, you can still release with a new key, but every phone must uninstall the app once to switch to it.

> The key files are listed in `.gitignore` so they can't be committed by accident. Never commit them.

### 10.2 Make a release

**First, write the release notes:** add a section for the new version at the top of [`CHANGELOG.md`](CHANGELOG.md) on `main`, e.g.

```markdown
## [1.3.0]

### New
- …

### Fixed
- …
```

(If there's no section for the version, the workflow falls back to GitHub's generated notes and shows a warning.)

**Option A: one click in Actions** (works from the phone's browser too)

1. Repository → **Actions** → **Release** (left side) → **Run workflow**.
2. Type the version, e.g. `1.3.0`, and click **Run workflow**.
3. After about 3–5 minutes a new release **v1.3.0** appears under **Releases** with `CallSync-1.3.0.apk`. Phones with Call Sync see "Update available" the next time they open the app.

**Option B: from the Releases page** (if you want to write the notes yourself)

1. Repository → **Releases → Draft a new release**.
2. **Choose a tag** → type `v1.2.0` → *Create new tag on publish*.
3. Write a title and notes, or leave the notes empty to use the CHANGELOG section. Then **Publish release**.
4. The workflow builds the APK and attaches it to that release a few minutes later.

**Option C: command line:** `gh release create v1.2.0 --generate-notes`, which works the same way as B.

If a run fails, open it in the **Actions** tab. The error says what to fix, e.g. missing secrets or a version that already exists.

### 10.3 Version numbers

Use `MAJOR.MINOR.PATCH` (e.g. `1.2.0`) and always go **higher** than the previous release:

- **PATCH** (1.2.0 → 1.2.1): bug fixes.
- **MINOR** (1.2.1 → 1.3.0): new features.
- **MAJOR** (1.3.0 → 2.0.0): big changes.

The workflow turns the version into Android's internal version code (`1.2.3` → `10203`), so phones accept each new release as an update. Minor and patch must stay between 0 and 99.

### 10.4 Moving from test builds

The APKs sent before releases existed were signed with a temporary key. To switch a phone to releases:

1. **Host phone:** tap **Sync now** first, so the Google Sheet has every call.
2. Uninstall Call Sync, install the release APK, and set the phone up again (role, permission, format, folder, Google Sheets URL, time).
   - The sheet keeps all calls. The app re-uploads the phone's call log and the sheet skips calls it already has, so there are no duplicates.
   - The host's file starts again from the calls still in the phone's call log. Older calls remain in the Google Sheet.
3. **Receiver phones:** uninstall, install the release, choose Receiver and paste the share link again.

### 10.5 Test builds

Every push also runs **Build APK** in Actions, which produces a **dev** APK (artifact `CallSync-dev-apk`, signed with a throwaway test key). It installs as a separate app called **Call Sync (dev)** next to the real one, which is handy for trying changes before releasing.

---

## 11. Building from source

Requirements: JDK 17+ and the Android SDK (Android Studio includes both).

```bash
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug       # dev APK: app/build/outputs/apk/debug/app-debug.apk
```

Signed release build on your computer: create `keystore.properties` in the repository root (git-ignored):

```properties
storeFile=/full/path/to/callsync-release.jks
storePassword=your-password
```

then run `./gradlew :app:assembleRelease -PversionName=1.2.0 -PversionCode=10200`.

To check the receiver against a real sheet (keep real links out of the code):
`SHEET_LINK="https://docs.google.com/spreadsheets/d/…/edit" ./gradlew :app:testDebugUnitTest`

**Screenshots** in `docs/screenshots/` are rendered from the real screens with demo data. They're regenerated by the **Screenshots** workflow (download the `screenshots` artifact) or locally:
`./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*Screenshots*'`

### Project layout

| Path | What it does |
| --- | --- |
| `app/src/main/java/com/callsync/app/data/` | Call log reader, local database of every call, settings |
| `…/export/` | CSV, Excel (.xlsx) and PDF writers (no third-party libraries) |
| `…/sync/` | Host sync: read → store → write file → copy to folder → Google Sheets; background schedules for both roles |
| `…/remote/` | Receiver: share-link parsing, sheet download (full or last few days), CSV parsing, offline copy, background check |
| `…/notify/` | Receiver: new-call notifications |
| `…/appcalls/` | Host: records WhatsApp calls from WhatsApp's notifications |
| `…/contact/` | Phone number matching and WhatsApp number formatting |
| `…/diag/` | The diagnostic log: writing it, the checks for what looks wrong, saving it to Downloads |
| `…/update/` | Update check and download from GitHub releases |
| `…/ui/` | Screens (Jetpack Compose): welcome, role picker, host, receiver call log, contact history, actions sheet, settings, quick texts, about |
| `app/src/screenshotTest/` | Renders the README screenshots with demo data |
| `apps-script/Code.gs` | Google Apps Script (version 3) that receives uploads into the sheet: calls, WhatsApp calls, messages, several phones |
| `apps-script/Code-v1.gs` | The old script (calls only), kept for reference |
| `apps-script/test/code.test.js` | Tests for the script with a fake SpreadsheetApp: `node apps-script/test/code.test.js` |
| `docs/google-sheets-setup.md` | The setup guide, also bundled in the app |
| `scripts/create-signing-key.sh` | Creates the release signing key |
| `.github/workflows/build.yml` | Tests + dev APK on every push |
| `.github/workflows/release.yml` | Signed release APK + GitHub Release with notes from `CHANGELOG.md` |
| `.github/workflows/screenshots.yml` | Regenerates the screenshots |
| `CHANGELOG.md` | What changed in each version (used for release notes) |

---

## 12. License

Copyright © 2026 Pavan Kalyan Neerukonda.

Call Sync is free software: you can redistribute it and/or modify it under the terms of the [GNU General Public License](LICENSE) as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It is distributed in the hope that it will be useful, but **without any warranty**; without even the implied warranty of merchantability or fitness for a particular purpose. See the [GNU General Public License](LICENSE) for more details.

In short: you may use, study, share and change Call Sync. If you share it, or an app built from its code, you must:

- **give credit:** keep the copyright notice above and the author attribution below, also in the app's About screen (the GPL calls this the *Appropriate Legal Notices*);
- **say what you changed**, with the date;
- **share the source:** release your whole app's source code under the GPL too, so it can't become a closed-source app.

**Additional term (GPL section 7(b)):** copies and modified versions of Call Sync, and apps that contain its code, must keep the author attribution *"Based on Call Sync by Pavan Kalyan Neerukonda (https://github.com/pavan-98/call-sync)"* in the Appropriate Legal Notices they show, such as an About screen.

Versions up to 1.6.0 were released under the MIT License, and copies of those versions stay under it.

Contributions, bug reports and ideas are welcome in [Issues](https://github.com/pavan-98/call-sync/issues).
