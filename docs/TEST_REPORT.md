# OCR validation report

Status: **implementation scaffold; device validation pending**
Date: 2027-01-01

## Completed in this workspace

- Unit tests have been added for quote field normalization, missing fields, quantity units, and order-book prices.
- `scripts/evaluate.py` compares exported OCR JSON against human-labeled JSON and reports field exact-match accuracy, character error rate, and confidence-bin accuracy.
- The Android demo accepts multiple local images and exports JSON.

## Not yet measured

No genuine Tonghuashun or East Money screenshots, human annotations, Android device/emulator, Android SDK, APK, or AAR were available in the workspace at report time. Therefore no real-screenshot accuracy, Tiny-vs-Small comparison, on-device performance, or installability result is claimed here.

## Required acceptance run

Collect consented screenshots from both apps covering auction timeline and order-book layouts, label visible fields in `docs/evaluation/labels.example.json`, run the evaluator, and record device model, Android version, app versions, sample count, exact match/CER, confidence bins, cold/warm latency, and model profile in this report before release. Do not treat generated/synthetic screenshots as real-world validation.
