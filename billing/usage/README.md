# Usage trends and forecasting

Build a History for one account and cumulative import register from confirmed timestamped readings. Supply the meter serial, reset segment, multiplier and the time each reading became available. Deduplicate identical readings before differencing. Conflicting records, counter decreases and meter or multiplier changes interrupt coverage. The caller must resolve corrections or provide separate segment evidence.

Use bucket for an Indian calendar day, Monday-based week or calendar month. usage accepts any half-open interval. coveredKWh may represent partial coverage. totalKWh exists only for complete coverage. Splitting a measured interval across a boundary estimates the allocation at a uniform rate. changePercent compares totals for caller-selected periods. Compare like durations or explain differences in period length.

forecast takes a billing-cycle start and projects until the next monthly anniversary. It uses up to seven recent days weighted by interval duration. It needs complete cycle-to-date coverage, two recent intervals spanning at least three days, and a last reading at most three days old. A recent interval longer than seven days disables projection. The low and high scenarios continue the slowest and fastest observed recent interval averages. They are illustrative scenarios, not calibrated confidence limits. Equal scenarios mean equal observed rates and do not guarantee future consumption.

Call price with a confirmed UP or Maharashtra account and expected full-period adjustments. Inspect the tariff result and its issues before displaying a net amount. Use crossing with a confirmed applicable slab ceiling for a projected crossing date. The account, category and register belong to the caller's shared account model.

backtest produces a held-out error and a baseline error per cutoff. The baseline extrapolates the average from cycle start. Predictions use only evidence available by the cutoff. Scoring needs an independently retained later history with complete cycle coverage and measured boundary readings.

Run from the repository root with Kotlin and Java on PATH.

```sh
kotlinc billing/tariff/src/main/kotlin billing/usage/src/main/kotlin billing/usage/src/test/kotlin -Werror -include-runtime -d usage-tests.jar
java -jar usage-tests.jar
```
