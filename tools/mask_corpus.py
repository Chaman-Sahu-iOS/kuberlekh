#!/usr/bin/env python3
"""Turn raw SMS exports into a masked test corpus.

Input : corpus/raw/ in any of these formats
  *.xml       SMS Backup & Restore export
  *.adb.txt   output of: adb shell "content query --uri content://sms/inbox --projection address:date:body ..."
  *.txt       hand-copied messages, one per line:  SENDER | message text
  *.notif.txt payment-app notifications from the debug sample collector:  PACKAGE | text
Output: corpus/masked/messages.jsonl       (SMS; one money message per line, personal details masked)
        corpus/masked/notifications.jsonl  (notifications, same format with source NOTIFICATION)
An output file is only rewritten when that kind of input is present.

SECURITY:
- corpus/raw/ is git-ignored; never commit it. Delete raw files once masked.
- Only messages from bank/merchant headers (e.g. VM-HDFCBK) are kept; chats from phone numbers are dropped.
- OTPs and promotions are dropped. Account/card/reference/phone numbers are replaced with
  random digits of the same length (consistently per value), UPI IDs and emails get pseudonyms,
  and balances are replaced. Amounts and merchant names are kept because templates need them,
  so keep the repo private.
"""
import glob, hashlib, json, pathlib, random, re, sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
RAW = ROOT / "corpus/raw"
OUT = ROOT / "corpus/masked/messages.jsonl"
OUT_NOTIF = ROOT / "corpus/masked/notifications.jsonl"
# Masked notifications that were dropped, to check nothing useful was thrown away (git-ignored like the rest).
OUT_NOTIF_DROPPED = ROOT / "corpus/masked/notifications-dropped.jsonl"

# Same allowlist as AlertFilter.DEFAULT_NOTIFICATION_PACKAGES (shared/.../parse/AlertFilter.kt).
NOTIF_PACKAGES = {
    "com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp",
    "com.dreamplug.androidapp", "in.swiggy.android", "com.application.zomato", "com.zeptoconsumerapp",
    "com.grofers.customerapp", "in.amazon.mShop.android.shopping", "com.flipkart.android",
}

HEADER = re.compile(r"^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$", re.I)
OTP = re.compile(r"\b(otp|one[\s-]?time\s+pass(word|code)|verification\s+code|passcode)\b", re.I)
MONEY_VERB = re.compile(r"\b(spent|debited|credited|sent|paid|withdrawn|received|refund(ed)?|trf|transferred|purchase|payment of)\b", re.I)
# Payment apps often say "Payment successful" or "₹200 to Ramesh" without a bank-style verb.
NOTIF_MONEY = re.compile(r"(\b(successful(ly)?|payment|money|cashback|refund|upi)\b|(rs\.?|inr|₹)\s?\d)", re.I)
PROMO = re.compile(r"\b(pre[\s-]?approved|apply now|offer|win|loan of|limit (increase|enhance)|t&c|click here|upgrade now|exclusive)\b", re.I)
CURRENCY_BEFORE = re.compile(r"(rs\.?|inr|₹)\s*$", re.I)

SALT = random.SystemRandom().getrandbits(64).to_bytes(8, "big")  # new salt per run: pseudonyms can't be reversed

def pseudo_digits(value: str) -> str:
    h = hashlib.sha256(SALT + value.encode()).hexdigest()
    digits = "".join(str(int(c, 16) % 10) for c in h)
    return digits[: len(value)]

def mask(text: str) -> str:
    text = re.sub(r"([A-Za-z0-9._%+-]+)@([A-Za-z0-9.-]+)",
                  lambda m: f"user{pseudo_digits(m.group(1))[:4]}@{m.group(2)}", text)
    text = re.sub(r"((?:avl|avbl|available)\.?\s*(?:bal(?:ance)?|limit|lmt|credit limit)[^0-9]{0,12})(\d[\d,]*(?:\.\d+)?)",
                  lambda m: m.group(1) + re.sub(r"\d", "9", m.group(2)), text, flags=re.I)
    def digits(m):
        before = text_ref[0][max(0, m.start() - 5):m.start()]
        if CURRENCY_BEFORE.search(before):
            return m.group(0)  # keep transaction amounts
        return pseudo_digits(m.group(0))
    text_ref = [text]
    text = re.sub(r"(?<![\d,./-])\d{4,}(?![\d,/-])", digits, text)
    return text

def keep(sender: str, body: str, source: str = "SMS"):
    if source == "NOTIFICATION":
        if sender.strip() not in NOTIF_PACKAGES: return "not_allowlisted_app"
    elif not HEADER.match(sender.strip()): return "chat_or_unknown_sender"
    if OTP.search(body): return "otp"
    if not MONEY_VERB.search(body) and not (source == "NOTIFICATION" and NOTIF_MONEY.search(body)): return "not_money"
    if PROMO.search(body) and not re.search(r"(rs\.?|inr|₹)\s?\d", body, re.I): return "promo"
    return None

def read_xml(path):
    for sms in ET.parse(path).getroot().iter("sms"):
        if sms.get("type") not in (None, "1"):  # 1 = received
            continue
        yield sms.get("address", ""), sms.get("body", ""), int(sms.get("date", "0") or 0)

ROW = re.compile(r"^Row:\s*\d+\s+address=(.*?),\s*date=(\d+),\s*body=(.*)$")

def read_adb(path):
    current = None
    for line in pathlib.Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
        m = ROW.match(line)
        if m:
            if current: yield current
            current = [m.group(1).strip(), m.group(3), int(m.group(2))]
        elif current is not None:
            current[1] += "\n" + line  # message body continued on the next line
    if current: yield current

def read_txt(path):
    for line in pathlib.Path(path).read_text(encoding="utf-8", errors="replace").splitlines():
        if "|" not in line: continue
        sender, body = line.split("|", 1)
        # Newer samples: "package | postedAtMillis | text"; older ones have no time.
        when, rest = (body.split("|", 1) + [""])[:2]
        if when.strip().isdigit() and rest:
            yield sender.strip(), rest.strip(), int(when.strip())
        else:
            yield sender.strip(), body.strip(), 0

def read_any(path):
    p = str(path)
    if p.endswith(".xml"): return read_xml(p)
    if p.endswith(".adb.txt"): return read_adb(p)
    if p.endswith(".txt"): return read_txt(p)
    return []

def write_jsonl(path, rows, label):
    path.write_text("\n".join(json.dumps(k, ensure_ascii=False) for k in rows) + ("\n" if rows else ""), encoding="utf-8")
    print(f"kept {len(rows)} {label} -> {path.relative_to(ROOT)}")

def main():
    files = sorted(f for f in glob.glob(str(RAW / "*")) if f.endswith((".xml", ".txt")))
    if not files:
        sys.exit("Put SMS exports (.xml, .adb.txt, .txt) or notification samples (.notif.txt) in corpus/raw/ first.")
    out = {"SMS": [], "NOTIFICATION": []}
    dropped, seen = {}, set()
    per_app, notif_dropped = {}, []
    for f in files:
        source = "NOTIFICATION" if f.endswith(".notif.txt") else "SMS"
        for sender, body, date in read_any(f):
            reason = keep(sender, body, source)
            if source == "NOTIFICATION":
                k = (sender.strip(), "dropped" if reason else "kept")
                per_app[k] = per_app.get(k, 0) + 1
                if reason and reason != "not_allowlisted_app":
                    notif_dropped.append({"sender": sender.strip(), "reason": reason, "receivedAt": date, "text": mask(body)})
            if reason:
                dropped[reason] = dropped.get(reason, 0) + 1
                continue
            masked = mask(body)
            if (source, masked) in seen: continue
            seen.add((source, masked))
            rows = out[source]
            prefix = "n" if source == "NOTIFICATION" else "m"
            rows.append({"id": f"{prefix}{len(rows)+1}", "source": source,
                         "sender": sender.strip() if source == "NOTIFICATION" else sender.strip().upper(),
                         "receivedAt": date, "text": masked})
    if any(not f.endswith(".notif.txt") for f in files):
        write_jsonl(OUT, out["SMS"], "SMS money messages")
    if any(f.endswith(".notif.txt") for f in files):
        write_jsonl(OUT_NOTIF, out["NOTIFICATION"], "notifications")
        write_jsonl(OUT_NOTIF_DROPPED, notif_dropped, "dropped notifications (for checking)")
        print("per app (kept / dropped):")
        for app in sorted({a for a, _ in per_app}):
            print(f"  {app}: {per_app.get((app, 'kept'), 0)} / {per_app.get((app, 'dropped'), 0)}")
    print("dropped:", dropped)
    print("Next: python3 tools/validate_templates.py corpus/masked/<file>.jsonl")
    print("SECURITY: now delete the files in corpus/raw/.")

if __name__ == "__main__":
    main()
