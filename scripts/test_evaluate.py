import unittest

from evaluate import FIELD_KEYS, KEY_FIELD_KEYS, evaluate, evaluate_chart, field_text, format_accuracy


def labeled(image_id, **overrides):
    fields = {key: None for key in FIELD_KEYS}
    fields.update(overrides)
    return {"id": image_id, "fields": fields}


class EvaluatorTests(unittest.TestCase):
    def test_field_catalog_covers_all_engine_output_fields(self):
        self.assertEqual(len(FIELD_KEYS), 26)
        self.assertTrue({
            "volumeRatio", "auctionAmountWan", "auctionTurnoverRate",
            "floatMarketCapYi", "limitUpSealSuccessRate", "limitUpCountOneYear",
            "nextDayOpenChangePercent", "nextDayCloseChangePercent",
            "tradeDate", "isFirstBoard", "boardHeight",
            "bidVolumesHands", "askVolumesHands",
        }.issubset(set(FIELD_KEYS)))
        self.assertEqual(set(KEY_FIELD_KEYS), {
            "stockCode", "lastPrice", "changePercent", "openPrice",
            "highPrice", "lowPrice", "previousClose",
        })

    def test_missing_prediction_is_counted_as_failed_image_and_fields(self):
        labels = [labeled("present", stockCode="000001"), labeled("missing", stockCode="600000")]
        predictions = [{
            "id": "present",
            "fields": labeled("present", stockCode="000001")["fields"],
            "confidence": 0.95,
        }]
        metrics = evaluate(labels, predictions)
        self.assertEqual(metrics["image_count"], 2)
        self.assertEqual(metrics["exact_images"], 1)
        self.assertEqual(metrics["field_count"], 2 * len(FIELD_KEYS))
        self.assertEqual(metrics["correct_fields"], len(FIELD_KEYS))
        self.assertEqual(metrics["missing_ids"], ["missing"])

    def test_character_error_rate_uses_field_content_not_json_syntax(self):
        labels = [labeled("one", stockCode="000001", stockName="平安银行")]
        predictions = [{
            "id": "one",
            "fields": labeled("one", stockCode="00001", stockName="平安银行")["fields"],
        }]
        metrics = evaluate(labels, predictions)
        self.assertEqual(metrics["edits"], 1)
        self.assertEqual(metrics["reference_characters"], 10)

    def test_list_field_is_compared_and_flattened(self):
        self.assertEqual(field_text(["10.1", "10.2"]), "10.110.2")
        labels = [labeled("one", bidPrices=["10.1", "10.2"])]
        predictions = [{"id": "one", "fields": labeled("one", bidPrices=["10.1"])["fields"]}]
        metrics = evaluate(labels, predictions)
        self.assertEqual(metrics["per_field"]["bidPrices"], [1, 0])

    def test_empty_accuracy_denominator_is_reported_as_not_annotated(self):
        self.assertEqual(format_accuracy(0, 0), "N/A (0 annotated)")
        self.assertEqual(format_accuracy(1, 2), "1/2 (50.00%)")

    def test_unannotated_fields_are_excluded_from_accuracy_denominators(self):
        labels = [{"id": "partial", "fields": {"stockCode": "000001", "lastPrice": None}}]
        predictions = [{
            "id": "partial",
            "fields": {"stockCode": "000001", "lastPrice": None, "changePercent": "9.9%"},
            "confidence": 0.91,
        }]
        metrics = evaluate(labels, predictions)
        self.assertEqual(metrics["field_count"], 2)
        self.assertEqual(metrics["correct_fields"], 2)
        self.assertEqual(metrics["key_field_count"], 2)
        self.assertEqual(metrics["key_field_correct"], 2)
        self.assertEqual(metrics["per_field"].keys(), {"stockCode", "lastPrice"})

    def test_duplicate_ids_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "Duplicate image id"):
            evaluate([labeled("same"), labeled("same")], [])

    def test_chart_curve_and_bar_metrics_use_nearest_x_sample(self):
        labels = [dict(labeled("chart"), auctionChart={
            "linePoints": [{"x": 0.2, "y": 0.4}, {"x": 0.8, "y": 0.7}],
            "bars": [{"x": 0.25, "color": "RED", "height": 0.3},
                     {"x": 0.75, "color": "GREEN", "height": 0.5}],
        })]
        predictions = [dict(labeled("chart"), auctionChart={"samples": [
            {"x": 0.2, "lineY": 0.41, "barColor": "RED", "barHeight": 0.31},
            {"x": 0.8, "lineY": 0.69, "barColor": "GREEN", "barHeight": 0.49},
        ]})]
        chart = evaluate(labels, predictions)["chart"]
        self.assertEqual(chart["line_points"], 2)
        self.assertEqual(chart["line_within_tolerance"], 2)
        self.assertAlmostEqual(chart["line_mae"], 0.01, places=5)
        self.assertEqual(chart["bar_color_correct"], 2)
        self.assertAlmostEqual(chart["bar_height_mae"], 0.01, places=5)

    def test_chart_metrics_do_not_match_samples_across_missing_spans(self):
        labels = [dict(labeled("gap"), auctionChart={
            "linePoints": [{"x": 0.5, "y": 0.5}],
            "bars": [{"x": 0.5, "color": "RED", "height": 0.4}],
        })]
        predictions = [dict(labeled("gap"), auctionChart={"samples": [
            {"x": 0.1, "lineY": 0.2, "barColor": "RED", "barHeight": 0.2},
            {"x": 0.9, "lineY": 0.8, "barColor": "GREEN", "barHeight": 0.8},
        ]})]
        chart = evaluate(labels, predictions)["chart"]
        self.assertEqual(chart["line_missing"], 1)
        self.assertEqual(chart["line_mae"], 1.0)
        self.assertEqual(chart["bar_missing"], 1)
        self.assertEqual(chart["bar_color_accuracy"], 0.0)
        self.assertEqual(chart["bar_height_mae"], 1.0)

    def test_missing_chart_counts_as_missing_curve_and_bars(self):
        labels = [dict(labeled("chart"), auctionChart={
            "linePoints": [{"x": 0.5, "y": 0.5}],
            "bars": [{"x": 0.5, "color": "RED", "height": 0.4}],
        })]
        chart = evaluate(labels, [labeled("chart")])["chart"]
        self.assertEqual(chart["line_missing"], 1)
        self.assertEqual(chart["line_mae"], 1.0)
        self.assertEqual(chart["bar_missing"], 1)
        self.assertEqual(chart["bar_color_accuracy"], 0.0)

    def test_chart_metrics_are_not_fabricated_without_chart_annotations(self):
        chart = evaluate([labeled("plain")], [labeled("plain")])["chart"]
        self.assertEqual(chart["line_points"], 0)
        self.assertIsNone(chart["line_mae"])
        self.assertEqual(chart["bars"], 0)

    def test_key_field_accuracy_missing_wrong_and_low_confidence_are_reported(self):
        labels = [labeled("one", stockCode="000001", lastPrice="10.5",
                          changePercent="2.3%", stockName="测试")]
        predictions = [{
            "id": "one",
            "fields": labeled("one", stockCode="000001", lastPrice=None,
                              changePercent="2.0%", stockName="错误")["fields"],
            "confidence": 0.62,
        }]
        metrics = evaluate(labels, predictions)
        self.assertEqual(metrics["key_field_count"], 7)
        self.assertEqual(metrics["key_field_correct"], 5)
        self.assertEqual(metrics["missing_fields"], 1)
        self.assertEqual(metrics["wrong_fields"], 2)
        self.assertEqual(metrics["low_confidence_images"], 1)

    def test_unlabeled_extra_prediction_is_reported(self):
        metrics = evaluate([labeled("one")], [labeled("one"), labeled("extra")])
        self.assertEqual(metrics["extra_ids"], ["extra"])

    def test_unknown_annotation_field_is_rejected_instead_of_ignored(self):
        labels = [{"id": "one", "fields": {"stockCode": "000001", "stockCod": "000001"}}]
        with self.assertRaisesRegex(ValueError, "Unknown annotated field"):
            evaluate(labels, [])

    def test_chart_annotations_outside_normalized_range_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "in \\[0, 1\\]"):
            evaluate_chart({"linePoints": [{"x": 1.1, "y": 0.5}]}, None)
        with self.assertRaisesRegex(ValueError, "in \\[0, 1\\]"):
            evaluate_chart({"bars": [{"x": 0.5, "height": -0.1, "color": "RED"}]}, None)

    def test_invalid_chart_annotation_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "finite normalized"):
            evaluate_chart({"linePoints": [{"x": float("nan"), "y": 0.5}]}, None)


if __name__ == "__main__":
    unittest.main()
