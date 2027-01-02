#!/usr/bin/env python3
"""Compare OCR output against human labels, counting missing images and chart points as failures."""

import argparse
import json
import math
from collections import defaultdict
from pathlib import Path
from typing import Any

# Keep this list aligned with every field emitted by StockFields in
# StockOcrModels.kt. Evaluating only a subset silently inflates reported accuracy.
FIELD_KEYS = (
    "stockCode", "stockName", "lastPrice", "changePercent", "openPrice",
    "highPrice", "lowPrice", "previousClose", "volume", "turnover",
    "bidPrices", "askPrices", "bidVolumesHands", "askVolumesHands", "auctionTime", "volumeRatio",
    "auctionAmountWan", "auctionTurnoverRate", "floatMarketCapYi",
    "limitUpSealSuccessRate", "limitUpCountOneYear",
    "nextDayOpenChangePercent", "nextDayCloseChangePercent",
    "tradeDate", "isFirstBoard", "boardHeight",
)
CHART_LINE_TOLERANCE = 0.03
LOW_CONFIDENCE_THRESHOLD = 0.78
KEY_FIELD_KEYS = ("stockCode", "lastPrice", "changePercent", "openPrice", "highPrice", "lowPrice", "previousClose")


def edit_distance(left: str, right: str) -> int:
    row = list(range(len(right) + 1))
    for i, char_left in enumerate(left, 1):
        next_row = [i]
        for j, char_right in enumerate(right, 1):
            next_row.append(min(
                next_row[-1] + 1, row[j] + 1,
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


def finite_number(value: Any) -> float | None:
    try:
        number = float(value)
    except (TypeError, ValueError):
        return None
    return number if math.isfinite(number) else None


def format_accuracy(correct: int, total: int) -> str:
    """Format an exact-match metric without dividing by an empty annotation set."""
    if total <= 0:
        return "N/A (0 annotated)"
    return f"{correct}/{total} ({correct / total:.2%})"


def nearest_chart_sample(samples: list[dict], x: float) -> dict | None:
    valid = [sample for sample in samples if finite_number(sample.get("x")) is not None]
    if not valid:
        return None
    nearest = min(valid, key=lambda sample: abs(float(sample["x"]) - x))
    # The analyzer emits approximately uniform bucket-center samples. Do not
    # reuse a distant sample to score an annotated point inside a missing span.
    # A half-bucket tolerance allows normal center rounding but rejects gaps.
    tolerance = 0.55 / len(valid)
    return nearest if abs(float(nearest["x"]) - x) <= tolerance else None


def evaluate_chart(expected: dict | None, predicted: dict | None) -> dict:
    """Compare manually annotated normalized curve points and bar samples."""
    if expected is None:
        return {
            "line_points": 0, "line_mae": None, "line_within_tolerance": 0,
            "line_missing": 0, "bars": 0, "bar_color_correct": 0,
            "bar_color_accuracy": None, "bar_height_mae": None, "bar_missing": 0,
        }
    samples = predicted.get("samples", []) if isinstance(predicted, dict) else []
    line_errors = []
    line_within = line_missing = 0
    for point in expected.get("linePoints", []):
        x = finite_number(point.get("x"))
        target_y = finite_number(point.get("y"))
        if x is None or target_y is None or not 0.0 <= x <= 1.0 or not 0.0 <= target_y <= 1.0:
            raise ValueError("Chart line annotations require finite normalized x and y in [0, 1]")
        sample = nearest_chart_sample(samples, x)
        actual_y = finite_number(sample.get("lineY")) if sample else None
        if actual_y is None:
            line_errors.append(1.0)
            line_missing += 1
        else:
            error = abs(actual_y - target_y)
            line_errors.append(error)
            line_within += error <= CHART_LINE_TOLERANCE

    bar_errors = []
    bar_color_correct = bar_missing = 0
    bars = expected.get("bars", [])
    for bar in bars:
        x = finite_number(bar.get("x"))
        target_height = finite_number(bar.get("height"))
        target_color = str(bar.get("color", "NONE")).upper()
        if (x is None or target_height is None or not 0.0 <= x <= 1.0
                or not 0.0 <= target_height <= 1.0
                or target_color not in {"RED", "GREEN", "NONE"}):
            raise ValueError(
                "Chart bar annotations require normalized x/height in [0, 1] "
                "and RED, GREEN, or NONE color"
            )
        sample = nearest_chart_sample(samples, x)
        if sample is None:
            bar_errors.append(1.0)
            bar_missing += 1
            continue
        actual_height = finite_number(sample.get("barHeight"))
        if actual_height is None:
            actual_height = 0.0
        bar_errors.append(abs(actual_height - target_height))
        bar_color_correct += str(sample.get("barColor", "NONE")).upper() == target_color
        bar_missing += str(sample.get("barColor", "NONE")).upper() == "NONE" and target_color != "NONE"

    return {
        "line_points": len(line_errors),
        "line_mae": sum(line_errors) / len(line_errors) if line_errors else None,
        "line_within_tolerance": line_within,
        "line_missing": line_missing,
        "bars": len(bars),
        "bar_color_correct": bar_color_correct,
        "bar_color_accuracy": bar_color_correct / len(bars) if bars else None,
        "bar_height_mae": sum(bar_errors) / len(bar_errors) if bar_errors else None,
        "bar_missing": bar_missing,
    }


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
    key_total = key_correct = missing_fields = wrong_fields = 0
    low_confidence_images = 0
    exact_images = 0
    confidence_bins = [[0, 0] for _ in range(5)]
    chart_totals = evaluate_chart(None, None)
    chart_totals["line_error_sum"] = 0.0
    chart_totals["bar_height_error_sum"] = 0.0

    for expected in labels:
        actual = predicted_by_id.get(expected["id"])
        expected_fields = expected.get("fields", {})
        if not isinstance(expected_fields, dict):
            raise ValueError(f"Human label fields must be an object: {expected['id']}")
        unknown_fields = set(expected_fields) - set(FIELD_KEYS)
        if unknown_fields:
            raise ValueError(
                f"Unknown annotated field(s) for {expected['id']}: "
                + ", ".join(sorted(unknown_fields))
            )
        actual_fields = actual.get("fields", {}) if actual else {}
        image_exact = actual is not None
        for key in FIELD_KEYS:
            # A key omitted from the human label is unannotated and must not
            # enter any accuracy denominator. Explicit null means annotated empty.
            if key not in expected_fields:
                continue
            target = expected_fields[key]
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
            target_present = target is not None and target_text != ""
            predicted_present = predicted is not None and predicted_text != ""
            if target_present and not predicted_present:
                missing_fields += 1
            elif not is_correct:
                wrong_fields += 1
            if key in KEY_FIELD_KEYS:
                key_total += 1
                key_correct += is_correct

        exact_images += image_exact
        confidence = finite_number(actual.get("confidence", 0.0)) if actual else 0.0
        confidence = min(1.0, max(0.0, confidence or 0.0))
        if actual is not None and confidence < LOW_CONFIDENCE_THRESHOLD:
            low_confidence_images += 1
        bin_index = min(4, math.floor(confidence * 5))
        confidence_bins[bin_index][0] += 1
        confidence_bins[bin_index][1] += image_exact

        chart_expected = expected.get("auctionChart")
        chart_predicted = actual.get("auctionChart") if actual else None
        chart = evaluate_chart(chart_expected, chart_predicted)
        for key in ("line_points", "line_within_tolerance", "line_missing",
                    "bars", "bar_color_correct", "bar_missing"):
            chart_totals[key] += chart[key]
        if chart["line_mae"] is not None:
            chart_totals["line_error_sum"] += chart["line_mae"] * chart["line_points"]
        if chart["bar_height_mae"] is not None:
            chart_totals["bar_height_error_sum"] += chart["bar_height_mae"] * chart["bars"]

    missing = [image_id for image_id in label_ids if image_id not in predicted_by_id]
    extra = [image_id for image_id in prediction_ids if image_id not in set(label_ids)]
    chart_totals["line_mae"] = (
        chart_totals["line_error_sum"] / chart_totals["line_points"]
        if chart_totals["line_points"] else None
    )
    chart_totals["bar_height_mae"] = (
        chart_totals["bar_height_error_sum"] / chart_totals["bars"]
        if chart_totals["bars"] else None
    )
    chart_totals["bar_color_accuracy"] = (
        chart_totals["bar_color_correct"] / chart_totals["bars"]
        if chart_totals["bars"] else None
    )
    del chart_totals["line_error_sum"]
    del chart_totals["bar_height_error_sum"]
    return {
        "image_count": len(labels), "field_count": total_fields,
        "correct_fields": correct_fields, "exact_images": exact_images,
        "edits": edits, "reference_characters": reference_characters,
        "key_field_count": key_total, "key_field_correct": key_correct,
        "missing_fields": missing_fields, "wrong_fields": wrong_fields,
        "low_confidence_images": low_confidence_images,
        "low_confidence_threshold": LOW_CONFIDENCE_THRESHOLD,
        "per_field": dict(per_field), "confidence_bins": confidence_bins,
        "chart": chart_totals, "missing_ids": missing, "extra_ids": extra,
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
    print(f"Fields exact match: {format_accuracy(metrics['correct_fields'], metrics['field_count'])}")
    if metrics["reference_characters"]:
        cer = metrics["edits"] / metrics["reference_characters"]
        print(f"Character error rate: {metrics['edits']}/{metrics['reference_characters']} ({cer:.2%})")
    else:
        print(f"Character error rate: N/A (0 reference characters; {metrics['edits']} edit operations)")
    print(f"Key-field exact match: {format_accuracy(metrics['key_field_correct'], metrics['key_field_count'])}")
    print(f"Missing fields: {metrics['missing_fields']}; wrong fields: {metrics['wrong_fields']}")
    print(f"Low-confidence images (<{metrics['low_confidence_threshold']:.0%}): "
          f"{metrics['low_confidence_images']}/{metrics['image_count']}")
    print("Per-field exact match:")
    for key in FIELD_KEYS:
        count, correct = metrics["per_field"].get(key, (0, 0))
        print(f"  {key}: {format_accuracy(correct, count)}")
    print("Confidence calibration (bin: images, all-fields exact match):")
    for index, (count, exact) in enumerate(metrics["confidence_bins"]):
        if count:
            print(f"  [{index / 5:.1f}, {(index + 1) / 5:.1f}): {count}, {exact / count:.2%}")
    chart = metrics["chart"]
    if chart["line_points"] or chart["bars"]:
        print("Auction chart metrics (normalized coordinates):")
        if chart["line_points"]:
            print(f"  Curve MAE: {chart['line_mae']:.4f}; within {CHART_LINE_TOLERANCE:.0%}: "
                  f"{chart['line_within_tolerance']}/{chart['line_points']}; missing: {chart['line_missing']}")
        if chart["bars"]:
            print(f"  Bar color accuracy: {chart['bar_color_correct']}/{chart['bars']} "
                  f"({chart['bar_color_accuracy']:.2%}); height MAE: {chart['bar_height_mae']:.4f}; "
                  f"missing: {chart['bar_missing']}")
    if metrics["missing_ids"]:
        print("Missing prediction ids: " + ", ".join(metrics["missing_ids"]))
    if metrics["extra_ids"]:
        print("Unlabeled prediction ids: " + ", ".join(metrics["extra_ids"]))


if __name__ == "__main__":
    main()
