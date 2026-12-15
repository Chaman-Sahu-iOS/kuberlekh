# Test corpus

- `samples/synthetic.jsonl`: invented messages in common formats, with expected parse results. Safe to commit.
- `raw/`: your SMS exports (XML). **Git-ignored. Never commit. Delete after masking.**
- `masked/messages.jsonl`: output of `tools/mask_corpus.py`. Account, reference and phone numbers, UPI IDs,
  emails and balances are replaced. Amounts and merchant names are kept, so it is **git-ignored too** and stays on your Mac.
