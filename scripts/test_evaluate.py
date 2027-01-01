import unittest

from evaluate import FIELD_KEYS, evaluate, field_text


def labeled(image_id, **overrides):
    fields = {key: None for key in FIELD_KEYS}
    fields.update(overrides)
    return {"id": image_id, "fields": fields}


class EvaluatorTests(unittest.TestCase):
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
        self.assertEqual(metrics["correct_fields"], 2 * (len(FIELD_KEYS) - 1) + 1)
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

    def test_duplicate_ids_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "Duplicate image id"):
            evaluate([labeled("same"), labeled("same")], [])


if __name__ == "__main__":
    unittest.main()
