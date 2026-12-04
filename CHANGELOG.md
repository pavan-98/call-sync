# Changelog

All notable changes to Call Sync. The section for a version becomes its release notes on GitHub and in the app's update dialog.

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
