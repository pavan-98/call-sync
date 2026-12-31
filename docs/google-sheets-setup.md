# Google Sheets setup

Call Sync shares calls and text messages through a Google Sheet that you own. A small script in the sheet receives the uploads from the host phone. Do the setup once, on a computer if you can: the script editor is hard to use on a phone.

## 1. Create the sheet and add the script

1. Go to sheets.google.com and create a **Blank** spreadsheet. Name it, e.g. *Call Records*.
2. In the sheet open **Extensions → Apps Script**.
3. Delete the sample code (`function myFunction() {}`).
4. Paste the whole Call Sync script. Get it with **Copy script** or **Share script** at the top of this screen, from the release page on GitHub (`CallSync-GoogleSheets-Script.txt`), or from `apps-script/Code.gs` in the repository.
5. Click **Save**.

## 2. Publish it as a web app

1. Click **Deploy → New deployment**.
2. Click the gear next to *Select type* and choose **Web app**.
3. Set **Execute as: Me** and **Who has access: Anyone**. It must be *Anyone*, otherwise the app gets a Google sign-in page instead of the sheet.
4. Click **Deploy**, then **Authorize access** and choose your Google account.
5. Google shows *"Google hasn't verified this app"*. That's expected for your own script: click **Advanced → Go to (project name) (unsafe) → Allow**.
6. Copy the **Web app URL**. It ends in `/exec`.

## 3. Connect the host phone

1. On the host phone, under **Upload to Google Sheets**, paste the URL and tap **Save**.
2. Give the phone a name (e.g. *Shop*). It is written next to each call, which matters when several phones share the sheet.
3. The app syncs straight away. A **Call Records** tab appears in the sheet, and a **Messages** tab once text messages are turned on.

## 4. One sheet for several phones (optional)

Paste the **same** `/exec` URL into every host phone that should use this sheet, and give each phone its own name. Every row says which phone it came from. Receivers show each phone separately, with its own name and colour, and you can filter by phone.

You can also give every host phone its own sheet (repeat steps 1–3 for each). Receivers can follow up to 3 phones in all, from one sheet or several.

### Renaming a phone, or moving to a new one

Rename a host phone at any time under **This phone's name**: receivers follow the new name, and nothing else changes. Each host also has a **Phone ID** (shown under its name). It stays the same when the phone is renamed, when Call Sync is reinstalled, and when its data is cleared.

On a **new phone**, tap **Change** next to *Phone ID* and paste the old phone's ID, copied from the sheet's *Phone ID* column. Receivers then keep showing one phone instead of two.

## 5. Connect a receiver phone

1. In Google Sheets tap **Share**, set **General access** to **Anyone with the link** (Viewer) and tap **Copy link**.
2. Send the link to the receiver phone.
3. On the receiver choose **Receiver**, paste the link and tap **Connect**.

Use the share link (`docs.google.com/spreadsheets/…`) on receivers, not the `/exec` URL.

## Updating the script on a sheet you already use

Sheets set up with an older Call Sync script keep working, but can't store everything: version 1 has no text messages or several phones, and versions 1 and 2 have no WhatsApp calls (they wait on the host until you update). The host screen shows which version your sheet has. To update the **same** sheet, without losing anything:

1. Open the sheet and go to **Extensions → Apps Script**.
2. Select all the old code, delete it, and paste the new script. If you had set a `TOKEN`, set the same one again. Click **Save**.
3. Choose **setup** in the function list at the top and click **Run** (allow access if asked). This adds the columns that are missing (*Phone*, *Phone ID*, *App*) and a *Messages* tab. It's optional: the next upload does it too.
4. Click **Deploy → Manage deployments**, then the pencil icon, choose **Version: New version** and click **Deploy**. The URL stays the same, so nothing changes in the app.

If the old script was version 1, the host sends its calls once more on the next sync; the script marks the rows it already has as that phone's instead of adding them again.

Don't use *New deployment* when updating: it gives a new URL, which you would have to paste into every phone again.

## Protect the sheet with a token (optional)

Anyone who knows the `/exec` URL could add rows. To prevent that, set `const TOKEN = '';` in the script to a secret word, e.g. `const TOKEN = 'mango42';`, deploy a new version (as above), and add `?token=mango42` to the end of the URL on every host phone.

## If calls don't arrive

Open **Settings → Save diagnostic log** on the host and on the receiver. Each saves a file to **Downloads** that starts with what looks wrong on that phone. The code after *sheet* (e.g. `#1a2b3c4d`) must be the same in both files; if it isn't, the script belongs to another sheet than the one the receiver follows.

## Privacy

Anyone with the sheet's share link can see every number, name and message in it, including codes sent by banks and apps. Only share it with people you trust. To stop sharing, set *General access* back to **Restricted**.
