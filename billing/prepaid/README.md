# Prepaid Guard

Pure Kotlin/JVM code for the shared app. Run from the repository root with Kotlin and Java on PATH.

```sh
kotlinc billing/tariff/src/main/kotlin billing/prepaid/src/main/kotlin billing/prepaid/src/test/kotlin -Werror -include-runtime -d build/prepaid-tests.jar
java -cp build/prepaid-tests.jar bijlicheck.billing.prepaid.PrepaidGuardTestKt
```

- Use `PrepaidText.suggest` for labelled English or Hindi message text. Confirm the suggested details or enter the transaction manually. Preserve the same transaction reference and occurrence time on redelivery. The host owns message permissions, local evidence and storage.
- Call `PrepaidGuard.audit(window, events, asOf)` with a confirmed account and local midnight balances. End date is exclusive in India. Pass known records including later credits when replaying old periods. Set historyComplete only after checking coverage. Reconcile bank payments separately using a confirmed shared linkId. A pending payment can coexist with a balanced wallet.
- Use `Audit.checkDays` with independent expected totals including fixed charges and taxes. `MeterPeriod.check` uses readings and the existing monthly tariff engine. Include each adjustment once. Supply confirmed zeroes for known absent charges. Missing or disputed tariff inputs withhold a verdict. Differences mean observed minus expected.
- Use `Audit.forecast` with confirmed daily coverage. The default estimates assume the last 3–30 days of average deductions continue, excluding recharges and exceptional adjustments. The three-day warning and seven-day target are configurable. Earliest and latest scenarios use observed extremes. An open upper bound means some days had zero spend.
- Retain active alert keys per account and window. Show only new keys and clear resolved ones after replay. Include the separate deduction and forecast alerts in the host's notification handling.

See the [replay tests](src/test/kotlin/PrepaidGuardTest.kt) and [tariff examples](src/test/kotlin/IntegrationTest.kt).
