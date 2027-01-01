#!/usr/bin/env python3
"""Compare OCR batch JSON with a human-labeled JSON array."""

import argparse
import json
import math
from pathlib import Path

FIELD_KEYS = (
    "stockCode",
    "stockName",
    "lastPrice",
    "changePercent",
    "openPrice",
    "highPrice",
    "lowPrice",
    "previousClose",
    "volume",
    "turnover",
    "bidPrices",
    "askPrices",
    "auctionTime",
)


def edit_distance(left: str, right: str) -> int:
    row = list(range(len(right) + 1))
    for i, char_left in enumerate(left, 1):
        next_row = [i]
        for j, char_right in enumerate(right, 1):
            next_row.append(min(
                next_row[-1] + 1,
                row[j] + 1,
                row[j - 1] + (char_left != char_right),
            ))
        row = next_row
    return row[-1]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--predictions", required=True, type=Path)
    parser.add_argument("--labels", required=True, type=Path)
    args = parser.parse_args()

    predictions = json.loads(args.predictions.read_text(encoding="utf-8"))["results"]
    labels = json.loads(args.labels.read_text(encoding="utf-8"))
    predicted_by_id = {item["id"]: item for item in predictions}
    pairs = [(label, predicted_by_id[label["id"]]) for label in labels if label["id"] in predicted_by_id]
    missing = [label["id"] for label in labels if label["id"] not in predicted_by_id]
    if not pairs:
        raise SystemExit("No matching image ids between labels and predictions")

    total = correct = edits = characters = 0
    confidence_bins = [[0, 0] for _ in range(5)]
    for expected, actual in pairs:
        fields = actual.get("fields", {})
        for key in FIELD_KEYS:
            target = expected.get("fields", {}).get(key)
            predicted = fields.get(key)
            total += 1
            is_correct = predicted == target
            correct += is_correct
            target_text = json.dumps(target, ensure_ascii=False, separators=(",", ":")) if target is not None else ""
            predicted_text = json.dumps(predicted, ensure_ascii=False, separators=(",", ":")) if predicted is not None else ""
            edits += edit_distance(target_text, predicted_text)
            characters += len(target_text)
        confidence = float(actual.get("confidence", 0))
        bin_index = min(4, max(0, math.floor(confidence * 5)))
        confidence_bins[bin_index][0] += 1
        confidence_bins[bin_index][1] += all(
            fields.get(key) == expected.get("fields", {}).get(key) for key in FIELD_KEYS
        )

    print(f"Matched images: {len(pairs)} / {len(labels)}")
    print(f"Field exact match: {correct}/{total} ({correct / total:.2%})")
    print(f"Field CER: {edits}/{characters or 1} ({edits / (characters or 1):.2%})")
    print("Confidence calibration (bin: images, all-fields exact match):")
    for index, (count, exact) in enumerate(confidence_bins):
        if count:
            print(f"  [{index / 5:.1f}, {(index + 1) / 5:.1f}): {count}, {exact / count:.2%}")
    if missing:
        print("Missing prediction ids: " + ", ".join(missing))


if __name__ == "__main__":
    main()
