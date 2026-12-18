# Bill X-ray

Run from the repository root with Kotlin/JVM and Java on PATH.

```sh
kotlinc billing/tariff/src/main/kotlin billing/tariff/src/test/kotlin billing/xray/src/main/kotlin billing/xray/src/test/kotlin -Werror -include-runtime -d xray-tests.jar
java -cp xray-tests.jar bijlicheck.billing.xray.BillXrayTestKt
java -cp xray-tests.jar bijlicheck.billing.tariff.TariffTestKt
```

See [the test bills](src/test/kotlin/BillXrayTest.kt) for complete usage examples.

1. Enter a bill manually or use `BillText.extract` for label/value suggestions. It recognises colon or equals separators in local text. Supply OCR, PDF decoding and message access through the host app. Fall back to manual entry on cancellation, unreadable documents or incomplete fields. Preserve the original suggestions on correction. Never auto-confirm.
2. Map reviewed fields into `Bill`. Use the tariff enum names and the supplier's code. Use actual opening and closing cutoffs as the start and exclusive end. Normalise line items into signed rupees, including negative credits. Mark the breakdown complete only after accounting for every charge. Enter zero printed rounding only when confirmed.
3. Provide the independently confirmed account, meter, multiplier, dated readings and ledger amounts in `Evidence` and the tariff account. Unknown amounts stay null. Keep source IDs local.
4. Call `BillXray.verify(bill, evidence, account)`. Inspect each finding and call `explain(Language.HINDI)` or `explain(Language.ENGLISH)`. Differences are observed minus expected. Multiple findings can describe one problem, so never sum them as a refund. Keep the report and linked evidence together when integrating storage.

A match covers the supplied evidence only. When readings are missing, charge checks use the printed units and the report remains incomplete. Tariff dates, price conflicts and unknown amounts follow the [tariff engine's limits](../tariff/README.md).
