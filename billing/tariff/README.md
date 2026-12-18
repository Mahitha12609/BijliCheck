# Domestic tariff calculations

Use Kotlin/JVM with java.time (Android API 26+ or core library desugaring). Run from the repository root with kotlinc and Java on PATH.

```sh
kotlinc billing/tariff/src/main/kotlin billing/tariff/src/test/kotlin -Werror -include-runtime -d build/tariff-tests.jar
java -jar build/tariff-tests.jar
```

Call `Uppcl.calculate` or `Msedcl.calculate` with a confirmed domestic account and a single monthly cycle, ending on the exclusive anniversary date. Enter exact decimal kWh, kW and rupees. Rates are pinned to the [FY 2026–27 reference](../../docs/billing/reference/tariffs.json). Update Kotlin rates and independent test expectations together when an order changes.

- `Unsupported` reports invalid inputs or unsupported coverage. No proration, mixed tariffs, net metering or load conversions.
- `Calculation.lines` exposes signed components. `subtotal` sums only available lines. Show all `issues` and use only a non-null `netBeforeUtilityRounding` for a complete unrounded estimate.
- Supply confirmed fuel, taxes, other eligible current charges, arrears, credits and rounding carry through `BillAmounts`. Enter zero for confirmed absence. These amounts are externally supplied and cannot independently verify those same bill lines.
- UP estimates remain provisional pending dated publication evidence. MSEDCL consumption above 300 kWh shows the separate energy and wheeling components and blocks the net because the published 301–500 total differs by one paisa per kWh.
- Pass only eligible 09:00–17:00 units for Maharashtra solar rebates. For prompt payment use the prompt option and supply the payment timing in Maharashtra or arrears status in UP. Check overlapping discounts before relying on a subtotal.
