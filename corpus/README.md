# Test corpus

- `samples/synthetic.jsonl`: invented messages in common formats, with expected parse results. Safe to commit.
- `raw/`: your SMS exports (XML). **Git-ignored. Never commit. Delete after masking.**
- `masked/messages.jsonl`: output of `tools/mask_corpus.py`. Account, reference and phone numbers, UPI IDs,
  emails and balances are replaced. Amounts and merchant names are kept, so it is **git-ignored too** and stays on your Mac.

## Payment-app notification samples (debug builds)

1. App → Me → Payment app notifications → turn on notification access, then "Collect masked samples (testing)".
2. Use GPay / PhonePe / Swiggy etc. normally for a few days.
3. Pull the masked file (debug builds only) and mask again on the Mac:
   ```
   adb -s <device> exec-out run-as com.chamansahu.kuberlekh cat files/notif-samples.txt > corpus/raw/phone.notif.txt
   python3 tools/mask_corpus.py
   python3 tools/validate_templates.py corpus/masked/notifications.jsonl
   ```
4. Delete `corpus/raw/phone.notif.txt`, and "Delete samples" in the app.

