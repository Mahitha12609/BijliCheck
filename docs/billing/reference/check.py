"""Offline checks for the domestic reference tables. Run with Python 3.9+."""
import json
from pathlib import Path
from unittest import TestCase, main

HERE = Path(__file__).resolve().parent


def read(name):
    return json.loads((HERE / name).read_text(encoding="utf-8"))


tariffs = read("tariffs.json")
rights = read("rights.json")
sources = read("sources.json")


def slab_cost(units, ends, rates):
    """Monthly energy component in paise for a known slab schedule."""
    total = lower = 0
    for end, price in zip(ends, rates):
        upper = min(units, end) if end is not None else units
        total += (upper - lower) * price
        if upper == units:
            return total
        lower = upper
    raise ValueError("Slab coverage is incomplete")


class ReferenceChecks(TestCase):
    def test_source_coverage(self):
        def references(node):
            if isinstance(node, list):
                for item in node:
                    yield from references(item)
            if isinstance(node, dict):
                yield from node.get("sources", [])
                for item in node.values():
                    yield from references(item)

        self.assertEqual(set(references([tariffs, rights])), set(sources))
        for record in sources.values():
            self.assertTrue(record["locator"] and record["url"].startswith("https://"))
            if "sha256" in record:
                self.assertRegex(record["sha256"], r"^[0-9a-f]{64}$")

    def test_up_consumer_rates(self):
        up = tariffs["UP"]
        self.assertIsNone(up["effective_from"])  # Await dated publication evidence.
        life = up["lifeline"]
        self.assertEqual(life["gross_paise_per_kwh"] - life["subsidy_paise_per_kwh"],
                         life["payable_paise_per_kwh"])
        self.assertEqual(life["fixed_paise_per_kw"] + 100 * life["payable_paise_per_kwh"], 35000)
        table = up["standard"]
        # One full month, 2 billable kW, fixed plus energy only.
        for schedule, expected in [
            ("rural", [51500, 51885, 70750, 71250, 145750, 146300]),
            ("other_metered", [77000, 77550, 104500, 105100, 194500, 195150]),
        ]:
            with self.subTest(schedule=schedule):
                row = table[schedule]
                rates = row["payable_paise_per_kwh"]
                self.assertEqual(rates, [
                    gross - subsidy - cross for gross, subsidy, cross in zip(
                        row["gross_paise_per_kwh"], row["subsidy_paise_per_kwh"],
                        row["cross_adjustment_paise_per_kwh"])
                ])
                self.assertEqual([
                    2 * row["fixed_paise_per_billable_kw"] +
                    slab_cost(kwh, table["slab_ends_kwh_inclusive"], rates)
                    for kwh in (100, 101, 150, 151, 300, 301)
                ], expected)

    def test_mh_residential(self):
        row = tariffs["MH"]["standard"]
        totals = row["published_variable_paise_per_kwh"]
        combined = [e + w for e, w in zip(row["energy_paise_per_kwh"], row["wheeling_paise_per_kwh"])]
        self.assertEqual([a - b for a, b in zip(totals, combined)], [0, 0, 1, 0])
        self.assertEqual(row["block_variable_total_above_kwh"], 300)
        # Non-urban single phase, no adjustments, fixed plus variable only.
        self.assertEqual([
            row["fixed_paise_per_connection"]["single_phase"] +
            slab_cost(kwh, row["slab_ends_kwh_inclusive"], totals)
            for kwh in (0, 100, 101, 300)
        ], [13000, 68600, 69840, 316600])

    def test_rights_scope(self):
        self.assertFalse(rights["production_enabled"])
        self.assertFalse(tariffs["production_enabled"])
        notice = rights["postpaid_nonpayment"]
        self.assertEqual(notice["written_notice_minimum_clear_days"], 15)
        self.assertEqual(notice["MH"]["lt_minimum_days_bill_date_to_due"], 21)
        prepaid = rights["prepaid_exhaustion"]
        self.assertFalse(prepaid["apply_postpaid_notice_clock"])
        self.assertIsNone(prepaid["MH_additional_grace_days"])
        self.assertEqual(prepaid["UP_restoration_hours_from_recharge"], 2)


if __name__ == "__main__":
    main()
