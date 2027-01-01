#!/usr/bin/env python3
"""Compare OCR output against human labels, counting missing images as failures."""

import argparse
import json
import math
from collections import defaultdict
from pathlib import Path
from typing import Any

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


def field_text(value: Any) -> str:
    """Return only field content, excluding JSON quotes/brackets/punctuation."""
    if value is None:
        return ""
    if isinstance(value, list):
        return "".join(field_text(item) for item in value)
    if isinstance(value, dict):
        return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return str(value)


def evaluate(labels: list[dict], predictions: list[dict]) -> dict:
    label_ids = [item["id"] for item in labels]
    prediction_ids = [item["id"] for item in predictions]
    if len(label_ids) != len(set(label_ids)):
        raise ValueError("Duplicate image id in labels")
    if len(prediction_ids) != len(set(prediction_ids)):
        raise ValueError("Duplicate image id in predictions")
    if not labels:
        raise ValueError("No human-labeled images supplied")

    predicted_by_id = {item["id"]: item for item in predictions}
    per_field = defaultdict(lambda: [0, 0])
    total_fields = correct_fields = edits = reference_characters = 0
    exact_images = 0
    confidence_bins = [[0, 0] for _ in range(5)]

    for expected in labels:
        actual = predicted_by_id.get(expected["id"])
        expected_fields = expected.get("fields", {})
        actual_fields = actual.get("fields", {}) if actual else {}
        image_exact = actual is not None
        for key in FIELD_KEYS:
            target = expected_fields.get(key)
            predicted = actual_fields.get(key)
            is_correct = actual is not None and predicted == target
            total_fields += 1
            correct_fields += is_correct
            per_field[key][0] += 1
            per_field[key][1] += is_correct
            target_text = field_text(target)
            predicted_text = field_text(predicted)
            edits += edit_distance(target_text, predicted_text)
            reference_characters += len(target_text)
            image_exact = image_exact and is_correct

        exact_images += image_exact
        confidence = float(actual.get("confidence", 0.0)) if actual else 0.0
        if not math.isfinite(confidence):
            confidence = 0.0
        confidence = min(1.0, max(0.0, confidence))
        bin_index = min(4, math.floor(confidence * 5))
        confidence_bins[bin_index][0] += 1
        confidence_bins[bin_index][1] += image_exact

    missing = [image_id for image_id in label_ids if image_id not in predicted_by_id]
    extra = [image_id for image_id in prediction_ids if image_id not in set(label_ids)]
    return {
        "image_count": len(labels),
        "field_count": total_fields,
        "correct_fields": correct_fields,
        "exact_images": exact_images,
        "edits": edits,
        "reference_characters": reference_characters,
        "per_field": dict(per_field),
        "confidence_bins": confidence_bins,
        "missing_ids": missing,
        "extra_ids": extra,
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--predictions", required=True, type=Path)
    parser.add_argument("--labels", required=True, type=Path)
    args = parser.parse_args()

    predictions = json.loads(args.predictions.read_text(encoding="utf-8"))["results"]
    labels = json.loads(args.labels.read_text(encoding="utf-8"))
    metrics = evaluate(labels, predictions)

    print(f"Images exact match: {metrics['exact_images']}/{metrics['image_count']} "
          f"({metrics['exact_images'] / metrics['image_count']:.2%})")
    print(f"Fields exact match: {metrics['correct_fields']}/{metrics['field_count']} "
          f"({metrics['correct_fields'] / metrics['field_count']:.2%})")
    if metrics["reference_characters"]:
        cer = metrics["edits"] / metrics["reference_characters"]
        print(f"Character error rate: {metrics['edits']}/{metrics['reference_characters']} ({cer:.2%})")
    else:
        print(f"Character error rate: N/A (0 reference characters; {metrics['edits']} edit operations)")
    print("Per-field exact match:")
    for key in FIELD_KEYS:
        count, correct = metrics["per_field"][key]
        print(f"  {key}: {correct}/{count} ({correct / count:.2%})")
    print("Confidence calibration (bin: images, all-fields exact match):")
    for index, (count, exact) in enumerate(metrics["confidence_bins"]):
        if count:
            print(f"  [{index / 5:.1f}, {(index + 1) / 5:.1f}): {count}, {exact / count:.2%}")
    if metrics["missing_ids"]:
        print("Missing prediction ids: " + ", ".join(metrics["missing_ids"]))
    if metrics["extra_ids"]:
        print("Unlabeled prediction ids: " + ", ".join(metrics["extra_ids"]))


if __name__ == "__main__":
    main()
