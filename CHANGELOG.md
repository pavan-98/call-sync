# Changelog

All notable changes to Call Sync. The section for a version becomes its release notes on GitHub and in the app's update dialog.

## [1.7.0]

### New
- **WhatsApp calls** (host): turn on **Record WhatsApp calls** on the host screen and allow *notification access*. Voice and video calls made from then on, with WhatsApp or WhatsApp Business, are added to the file and the Google Sheet: who, when, incoming / outgoing / missed, and how long.
- WhatsApp doesn't share its call history, so Call Sync reads the notification WhatsApp shows during a call. It uses WhatsApp's call notifications only and ignores all others. Earlier calls can't be read, and the length can be a few seconds off.
- WhatsApp shows only the name of a saved contact. Allow *contacts* (optional) to add the number; otherwise it is taken from phone calls with that person, if there are any.
- **Receivers** show *WhatsApp* on these calls and in notifications (*"Missed WhatsApp call · Priya Nair"*), with a **WhatsApp** button to list only them.
- The file and the sheet have a new last column, **App**: *WhatsApp* or *WhatsApp video*, empty for phone calls.

### Changed
- **The Google Sheets script is now version 3.** Paste the new one into your sheet to upload WhatsApp calls (same sheet, same URL; see the setup guide). Until then they wait on the host, and everything else keeps working with the old script.
- The diagnostic log says whether WhatsApp calls can be recorded, and what WhatsApp's call notifications looked like, without names or numbers.

## [1.6.2]

### Fixed
- **New calls and messages not arriving, without any error, after a phone's clock was wrong once.** A single call or message dated in the future made the host stop reading new ones, and made receivers skip today's until their full download once a day. Dates in the future no longer matter for either. Install this version on **both** the host and the receivers.
- After updating, the host reads its whole call log (and its messages, if they are synced) once more, so calls skipped because of this are uploaded too, as far as Android still has them.

### New
- **Settings → Save diagnostic log**, on hosts and receivers: when calls or messages don't arrive although nothing shows an error, this saves a text file to **Downloads** that you can share. It starts with **what looks wrong** on that phone, then the state of the phone, its background work and the sheet, and a log of every sync, upload and download.
- While saving, a host asks the script whether it answers, and a receiver compares its list with the whole sheet, so calls that get lost on the way show up.
- Phone numbers, names, message texts and links are left out of the log. Nothing is sent anywhere unless you share the file.

### Changed
- The Google Sheets script now also tells the app how many rows the sheet has and a short code for the sheet it writes to, so the logs of a host and a receiver show whether both use the same sheet. Updating the script is optional: everything else works as before without it.

## [1.6.1]

### Fixed
- **The same phone shown twice on receivers.** After updating to 1.6.0, a phone could appear twice: once for the calls from before the update, and once for the calls after it. Receivers now see that both have the same calls and show one phone, with each call once. This also covers a phone that uploaded under a second Phone ID (Call Sync reinstalled, its data cleared, or a second copy of the app). Nothing needs changing in the sheet.
- Calls and messages that come back under another Phone ID are no longer announced as new.

### Changed
- **Renaming a host phone shows on receivers:** a phone is shown under the name set on the host, unless you named it on the receiver. Clear a name on the receiver to go back to the host's.
- **The Phone ID no longer changes** when Call Sync is reinstalled or its data is cleared. The host screen shows it, with **Copy**, and **Change** for carrying on as your old phone on a new one.
- **Settings → Phones →** a phone lists what it **also includes**, with **Show separately** in case two phones were wrongly taken for one.
- Call Sync is now free software under the **GNU GPL version 3 or later** (until 1.6.0 it was under the MIT License).

## [1.6.0]

### New
- **Text messages:** the host can also upload its SMS (received and sent) to the Google Sheet, into a new **Messages** tab. After you allow call-log access, Call Sync asks *"Also sync text messages?"*; you can change it later with the **Text messages** switch on the host screen. New messages are uploaded within a few seconds.
- **Messages on receivers:** a **Calls | Messages** switch at the top of the call log shows the texts, with search, phone chips, *All / Received / Sent* and the date filter. Contact history shows calls and messages together.
- **New-message notifications** with a **Reply** button. On by default; turn them off in **Settings → New-message notifications**.
- **One sheet for several phones:** paste the same script URL into several host phones and give each a name (**This phone's name** on the host screen). Every row says which phone it came from, and receivers show each phone in the sheet separately, with its own name and colour. Separate sheets per phone still work; a receiver follows up to 3 phones in all.
- **Messages in the file:** tick **Include text messages** in the File card to add them to the Excel file (own sheet), CSV (second table) or PDF (own section).
- **Welcome screen** for first-time users with the setup in four short steps.
- **Settings → Google Sheets setup:** the full setup guide inside the app, with **Copy script** and **Share script** buttons.

### Changed
- **New Google Sheets script (version 2).** Paste it into the sheet you already use and deploy a new version: the same sheet and URL keep working, the *Phone* and *Phone ID* columns and the *Messages* tab are added, and nothing already in the sheet is lost or duplicated. See *Updating the script* in the setup guide.
- Sheets with the old script keep working for calls. The host says when the script needs updating to upload messages.
- Columns are found by their header name, so columns you add at the end of a tab don't get in the way.
- The receiver checks for new calls and messages every minute while the app is open.

## [1.5.0]

### New
- **Follow up to 3 phones on a receiver:** add the Google Sheets of up to three host phones in **Settings → Phones → Add phone** and see all their calls in one call log. Each phone has a name and a colour, shown on its calls.
- **Pick a phone in the call log:** tap *All phones* or one phone's name at the top of the call log to see only its calls. Search, date and type filters work with it.
- **Choose where the call log opens:** **Settings → Open the call log on** sets *All phones* or one phone as the default.
- Missed-call notifications and contact history cover every phone and say which phone a call came from.
- **Style:** choose **Material 3** (the default) or **Material 3 Expressive** in Settings. Expressive has pill-shaped search and filters, rounded-square call icons, rounder cards and dialogs, bolder titles and springier screen transitions.

### Changed
- **Google Sheet link** and **Disconnect sheet** moved to **Settings → Phones**. Tap a phone to rename it, change its colour or sheet, or remove it.
- After updating, your sheet and its downloaded calls are kept as *Phone 1*, so nothing is downloaded again.

### Coming later
- The Google Sheets script will be changed so that several host phones can upload to the same sheet, with a column that says which phone each call is from.

## [1.4.1]

### Changed
- **Easier updates:** tapping **Update** downloads the new version and goes straight to Android's install pop-up. If Call Sync isn't allowed to install apps yet, that pop-up has a switch to allow it and then carries on with the install, so you no longer get sent to Settings and have to tap Update again.
- If you back out of the install, tapping **Update** again uses the version already downloaded.

### Fixed
- Words in *italics* in What's new and in the update notes no longer show asterisks around them.

## [1.4.0]

### New
- **Faster updates from the host:** choose how often it uploads (every 15 minutes, 30 minutes, hour, or once a day), and it also uploads within about two minutes after each call.
- **Missed-call notifications on receivers:** Call Sync checks the sheet in the background and tells you about new missed calls, with a **Call back** button. Choose *Missed calls*, *All new calls* or *Off*, and how often to check, in Settings.
- **Date filter in the call log:** Today, Yesterday, Last 7 days, Last 30 days, This month, or pick a day or a range in a calendar.

### Changed
- **Much smaller downloads:** receivers download only the last few days of the sheet (a few KB instead of the whole sheet). The whole sheet is still downloaded once a day.
- Host syncs that find no new calls no longer rewrite the file.

## [1.3.1]

### Changed
- **Call log icons:** new incoming, outgoing, missed and blocked icons, a little bigger and centred in their circles. Their colours are easier to see in dark mode.
- **Smoother motion:** screens slide in and out instead of fading, and going back follows your finger with Android's back gesture.
- Rows glide into place when you search or filter, and the Sync icon turns while it syncs.

## [1.3.0]

### New
- **Call directly:** a new setting that starts calls straight away instead of opening the phone app. Android asks for the phone calls permission the first time you turn it on.
- **New app icon.** On Android 13 and later it also follows your themed-icon colours.
- **What's new** and the **license** now open inside the app.

### Fixed
- Opening **About** no longer opens GitHub pages by itself, and its rows now respond when tapped.

## [1.2.0]

### New
- **Swipe actions in the call log:** swipe a call to the right to call, to the left to message.
- **Message options:** send an SMS or WhatsApp message, pick from **quick texts** (ready-made messages you can edit), copy or share the number, or add it to your contacts. Open them by swiping left or long-pressing a call.
- **Contact history:** tap the round icon next to a call to see every call with that person, plus totals for calls, missed calls and talk time.
- **Settings page:** phone role, theme (light / dark / system), sync when the app opens, swipe options, WhatsApp country code, quick texts and updates.
- **About page:** version, what's new, source code, report a problem, privacy, license and libraries.
- **In-app updates:** Call Sync checks GitHub for new versions, shows what's new, and downloads and installs the update for you.

### Changed
- The ⋮ menu is replaced by a ⚙️ Settings button on both host and receiver phones.
- Call Sync is now open source under the MIT License.

## [1.1.0]

### New
- **Host and receiver roles:** choose what each phone does on first launch.
- **Receiver call log:** paste a Google Sheets share link to see the host's calls, grouped by day, with search, filters, a Sync button, pull-to-refresh and tap-to-dial. Works offline with the last download.
- Signed releases on GitHub.

### Changed
- The daily upload only runs on host phones.

## [1.0.0]

### New
- Reads the phone's call log every day and keeps one Excel, CSV or PDF file with the full call history in a folder you choose.
- Optional upload of new calls to a Google Sheet through a small Apps Script.
- Keeps its own copy of every call, so the file keeps calls Android has already removed from its log.
