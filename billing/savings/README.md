# Personalised Saving Plan

Use `SavingPlan.build` with a single household's usage history, billing-cycle start, confirmed appliance profiles and tariff account. See the [worked examples](src/test/kotlin/SavingPlanTest.kt). This Kotlin library has no Android dependency.

Supply measured average active watts or a label rating, equivalent daily runtime, and a feasible target runtime or shift duration for each appliance. The source field distinguishes measurements from user estimates. Use a stable ID per physical appliance. A shift applies only to confirmed eligible MSEDCL solar hours (09:00–17:00 local time). Enter the appliance's estimated runtime outside that window and the account's projected solar units for the entire cycle. The reduction scenario assumes removed runtime was outside that window. The caller determines which changes suit the household.

The plan estimates the effect over the remaining **full** days in the cycle, using the usage forecast as the baseline. It retains the forecast's uncertainty flags. Each option has estimated kWh avoided, kWh shifted, revised consumption, tariff calculation and estimated rupee difference. Rank is by individual rupee saving, with unpriced options last. Inspect limits before displaying an option. Treat zero and negative estimates as such. No suggestions are generated without proposed appliance changes.

Pass selected choices together to get the combined estimate. The calculator first removes runtime, then shifts only hours still available, and prices the resulting household usage once. The full-cycle prices share the same account assumptions. Use the amountsFor callback to supply independently estimated full-cycle fuel adjustments, taxes and other applicable amounts at each consumption level. Monetary results are before final utility rounding. Unresolved UP effective dates mark an estimate provisional. Other missing or disputed tariff inputs withhold the rupee estimate.

Testing from the repository root with Kotlin and Java on PATH:

```sh
kotlinc billing/tariff/src/main/kotlin billing/usage/src/main/kotlin billing/savings/src/main/kotlin billing/savings/src/test/kotlin -Werror -include-runtime -d savings-tests.jar
java -jar savings-tests.jar
```

Household behaviour, actual appliance duty cycles and future tariff adjustments can change the realised savings.
