# SMS permissions declaration (Play Console → App content → Sensitive permissions)

Draft answers for **KuberLekh**. Google's allowed use that matches: **"SMS-based money management"**
("apps that track and manage budget"), in the SMS and Call Log permissions policy.

## Core functionality

**Selected:** SMS-based money management.

## Permissions requested

`READ_SMS`, `RECEIVE_SMS`

## Describe how the app uses these permissions (paste)

> KuberLekh is an expense tracker for India. Its core feature is recording the user's spending and money
> received automatically from the transaction alerts their bank sends by SMS (UPI, debit and credit card,
> net banking, wallet).
>
> RECEIVE_SMS: when a new SMS arrives from a bank or payment sender ID (for example "AD-HDFCBK"), the app
> reads the amount, date, payee, last four digits of the account and balance, and adds the transaction to
> the user's list. Messages from personal phone numbers and non-financial senders are ignored.
>
> READ_SMS: when the user turns on SMS capture, they can import the last 6 months of bank alerts once, so
> their history and monthly insights start complete.
>
> The permission is requested only when the user turns on SMS capture in Settings, with an explanation
> first; the app works without it (manual entry, statement import). The raw message text is never stored:
> only the parsed transaction fields are kept, in an encrypted database on the device. The app has no
> internet permission, so no SMS data ever leaves the phone, and it is never used for advertising or any
> other purpose.

## Why there is no alternative (paste)

> Indian banks send transaction alerts only by SMS (some also by email); they offer no public API for
> personal use. The SMS Retriever / User Consent APIs are only for one-time verification codes and can't
> read transaction alerts. Without SMS access the user would have to type every payment by hand, which is
> the problem the app solves.

## Video demonstration

Play asks for a link to a short video showing the feature (an unlisted YouTube video is fine). Record on a
test phone with sample bank SMS (no real account data):

1. Fresh install → open the app → Settings → turn on bank SMS → the explanation screen → allow.
2. "Import last 6 months" → spends appear.
3. Send a test bank SMS (from an emulator: Extended controls → Phone → SMS from "AD-HDFCBK") → the
   spend appears on Home within seconds.
4. Show that a personal SMS is not added.
5. Show Settings → Delete all data.

Keep it under 2 minutes. Blur or use fake numbers for anything personal.

## Before submitting

- Privacy policy URL is live and mentions SMS use (it does: `privacy-policy.html`).
- The release bundle requesting the permissions is uploaded to a track (the form appears then).
- In-app disclosure is shown before the permission request (Settings → bank SMS explanation).
