#!/usr/bin/env python3
"""Check parser templates against a message corpus (JSON Lines).

  python3 tools/validate_templates.py                          # synthetic samples (with expected results)
  python3 tools/validate_templates.py corpus/masked/messages.jsonl   # your masked real messages

Reports: matched / unmatched per sender, expected-vs-actual mismatches, and coverage %.
Gate 1 target: >= 95% of real money messages parsed correctly.
"""
import json, pathlib, re, sys
from collections import Counter

ROOT = pathlib.Path(__file__).resolve().parent.parent
TEMPLATES = ROOT / "parser-templates/v1/templates.json"
DEFAULT = ROOT / "corpus/samples/synthetic.jsonl"
FIELDS = ["amount", "account", "counterparty", "reference", "balance"]

def amount_to_paise(raw):
    s = raw.strip()
    for p in ("Rs.", "Rs", "INR", "₹"):
        if s.startswith(p): s = s[len(p):]
    s = s.strip().rstrip(".,").strip()
    # Same rule as AmountParser.kt, so the tool and the app agree on what is an amount.
    if not re.fullmatch(r"\d{1,3}(,\d{2,3})*(\.\d+)?|\d+(\.\d+)?", s): return None
    s = s.replace(",", "")
    rup, _, frac = s.partition(".")
    return int(rup) * 100 + int((frac[:2] or "0").ljust(2, "0"))

def load_ignore():
    data = json.loads(TEMPLATES.read_text(encoding="utf-8"))
    return [(re.compile(r["sender"], re.I) if r.get("sender") else None, re.compile(r["pattern"], re.I), r["id"])
            for r in data.get("ignore", [])]

def ignored(rules, msg):
    for snd, pat, rid in rules:
        if (snd is None or snd.search(msg.get("sender", ""))) and pat.search(msg["text"]):
            return rid
    return None

def load_templates():
    data = json.loads(TEMPLATES.read_text(encoding="utf-8"))
    out = []
    for t in data["templates"]:
        flags = re.I if t.get("ignoreCase", True) else 0
        out.append({**t,
                    "_sender": re.compile(t["sender"], re.I) if t.get("sender") else None,
                    "_pattern": re.compile(t["pattern"], flags)})
    return sorted(out, key=lambda t: -t.get("confidence", 0.5))

def parse(templates, msg):
    for t in templates:
        if t["source"] != msg.get("source", "SMS"): continue
        if t["_sender"] and not t["_sender"].search(msg.get("sender", "")): continue
        m = t["_pattern"].search(msg["text"])
        if not m: continue
        def g(field):
            i = t["groups"].get(field)
            v = m.group(i) if i is not None and i <= (m.lastindex or 0) else None
            return v.strip() if v and v.strip() else None
        amt = amount_to_paise(g("amount") or "")
        if not amt: continue
        acct = g("account")
        acct = "".join(c for c in acct if c.isdigit())[-4:] if acct else None
        cp = g("counterparty")
        cp = re.sub(r"\s+", " ", cp.rstrip(".,;")) if cp else None
        bal = g("balance")
        return {"template": t["id"], "role": t.get("role", "transaction"), "amount": amt, "account": acct if acct and len(acct) == 4 else None,
                "counterparty": cp, "reference": g("reference"), "balance": amount_to_paise(bal) if bal else None}
    return None

def main(path):
    templates = load_templates()
    rules = load_ignore()
    ignored_count = Counter()
    msgs = [json.loads(l) for l in pathlib.Path(path).read_text(encoding="utf-8").splitlines() if l.strip()]
    ok = bad = unmatched = skipped = 0
    unmatched_senders = Counter()
    enrich = 0
    for msg in msgs:
        exp = msg.get("expect")
        if exp and "drop" in exp:
            skipped += 1  # filter behaviour is covered by the Kotlin tests
            continue
        rid = ignored(rules, msg)
        if rid and not (exp and "template" in exp):
            ignored_count[rid] += 1
            continue
        got = parse(templates, msg)
        if got is None:
            unmatched += 1
            unmatched_senders[msg.get("sender", "?")] += 1
            if exp: print(f"MISS  {msg.get('id')}: expected {exp.get('template')}")
            continue
        if got["role"] == "enrich":
            enrich += 1
        if exp:
            diffs = {k: (exp[k], got.get(k)) for k in ["template"] + FIELDS if k in exp and exp[k] != got.get(k)}
            if diffs:
                bad += 1
                print(f"WRONG {msg.get('id')}: {diffs}")
            else:
                ok += 1
        else:
            ok += 1
    total = ok + bad + unmatched
    pct = 100.0 * ok / total if total else 0.0
    print(f"\n{total} money messages: {ok} parsed correctly, {bad} wrong, {unmatched} unmatched "
          f"({skipped} drop-cases skipped) -> coverage {pct:.1f}%")
    if enrich:
        print(f"Of these, {enrich} are merchant messages that only name a bank transaction (role=enrich)")
    if ignored_count:
        print(f"Not transactions (ignore rules): {sum(ignored_count.values())}  {dict(ignored_count)}")
    if unmatched_senders:
        print("Unmatched by sender (write templates for the top ones first):")
        for s, n in unmatched_senders.most_common(15):
            print(f"  {n:4d}  {s}")
    return 0 if bad == 0 and unmatched == 0 else 1

if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else DEFAULT))
