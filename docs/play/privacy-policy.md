# KuberLekh privacy policy

*Last updated: 2 January 2027*

KuberLekh ("the app") is a personal expense tracker made by Chaman Lal Sahu ("we"). This policy explains what
the app does with your information. In short: **everything stays on your phone. We never receive, collect,
sell or share any of your data.**

## The app works without internet

The Android app has no internet permission, and the iPhone app sends nothing to us or anyone else. There is no
account, no server, no advertising and no third-party analytics. We cannot see your data.

## What the app reads, and why

All of this is read and kept only on your phone, in a database encrypted with a key stored in your phone's
secure hardware (Android Keystore / iOS Keychain).

| What | Why | When |
| --- | --- | --- |
| **Bank SMS** (Android, `READ_SMS`, `RECEIVE_SMS`) | To record your spends and money received automatically from your bank's transaction alerts | Only after you turn on SMS capture in Settings. Only messages from bank and payment sender IDs are read; personal messages are skipped. The message text is not stored: only the amount, date, payee, account's last 4 digits and balance are kept |
| **Payment app notifications** (Android, optional) | To catch payments your bank doesn't send an SMS for | Only if you allow notification access in Android settings; only from a list of payment and banking apps |
| **Bank email notifications** (Android, optional) | Same, for banks that alert by email | Only if you turn it on; only notifications from bank senders. The app never signs in to your email |
| **Bank messages you pass in from Shortcuts** (iPhone, optional) | iPhone apps can't read SMS; the Shortcuts automation you set up hands the bank message to the app | Only if you set up the automation |
| **Bank statements you import** (CSV / Excel) | To add payments that had no alert | Only the file you pick; it is read once and not kept |
| **What you type** | Cash spends, notes, categories, names of people you split costs with, names on your bank accounts | When you enter them |
| **Camera** (optional) | To scan a friend's KuberLekh pairing QR code for split sync | Only when you tap "Scan QR code". Frames are read on the phone and never saved or sent |
| **Notifications** (optional) | A daily reminder to add cash spends | Only if you turn the reminder on |
| **Face ID / fingerprint** (optional) | App lock | Handled by your phone; the app never sees your biometric data |

## Sharing that you start

The app never sends anything by itself. These files are created only when you ask, and you choose where
they go:

- **Backup** (`.klbackup`): locked with a password you choose (AES-256). Optional automatic daily backup
  writes it to a folder you pick.
- **Spreadsheet** (CSV): not locked; the app warns you before exporting.
- **Split update** (`.klsplit`): your split entries with one friend (payee names, dates, amounts), encrypted
  so only your paired friend's phone can open it. You send it with an app of your choice.
- **Split summary text**: plain text you send to a friend from the share sheet.

## On-device usage log

To help fix problems, the app keeps a usage log on your phone (which screens and features were used, which
bank sender formats were not recognised). It contains no amounts, names, message text or account numbers, is
kept for 3 months, and you can view, export or clear it in Settings → Analytics & logs. If you tap **Send
report** or **Report a problem**, the app first shows you the whole report, then prepares it as a file and
opens the share sheet with our email filled in; it is sent only if you send it.

## Help and questions

Settings → Help & support has quick answers that work without internet. **Ask a question** opens your email
app with our address filled in; the app adds only its version and your phone model to the message. We use
reports and emails you send only to answer you and fix the app, keep them no longer than needed, and never
sell or share them.

Test versions given to testers (not the Play Store version) can also, if the tester turns it on, save masked
copies of payment app notifications (numbers, phone numbers and emails hidden) so the app can learn new
formats. Testers share them only by tapping Share samples.

## Keeping and deleting your data

Your data stays until you delete it. Settings → **Delete all data** removes everything from the app;
uninstalling the app removes it too. Backups and other files you saved elsewhere are yours to delete. Since we
hold no data, there is nothing for us to delete or hand over.

## Children

KuberLekh is meant for adults managing their own money and is not directed at children.

## Changes

If this policy changes, the new version will be posted at this address with a new date. If the app ever
needs internet (for example optional sync), it will ask you first and this policy will say exactly what is sent.

## Contact

Questions: **chamansahu.dev@gmail.com**
