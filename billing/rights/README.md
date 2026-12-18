# Disconnection Rights Check

Call `Rights.check(event, bill, balanceAtCut, restoration, holiday)` for one evidenced residential event. See the [test cases](src/test/kotlin/RightsTest.kt) and [source register](../../docs/billing/reference/sources.json). This library screens a reported cutoff for possible discrepancies. Each finding carries its rule, source and outcome. A clear result applies only to the evaluated checks.

The caller supplies the account's mode at the event, the actual cause, evidence references and a confirmed licensee-specific coverage interval (exclusive end). `Rights.VERSION` identifies the reviewed snapshot. It does not establish its effective dates. Unknown applicability returns unable to verify. Account identity and source documents must be verified by the host before combining inputs. Keep the input record with the report for complaint review.

For postpaid cases supply the legally effective notice service time, including applicable delivery requirements, and the bill dispatch date for UP or bill issue date for Maharashtra. Use null for missing evidence. A verified public holiday calendar and, for UP, the next working day are caller inputs. For arrears, use the date the sum first became due. Protest deposit is the amount paid under protest while the dispute is pending.

Pass restoration evidence only when evaluating restoration. Central working time uses a confirmed work calendar. State clocks use elapsed hours from their own triggers. Record actual recharge credit or qualifying payment separately from the UP complete application. An open cutoff requires confirmation that power remained off through the observation time. Conflicting or unresolved evidence needs review before drawing a conclusion. UP FAQs provide guidance only. The module neither infers a utility cutoff from phone charging nor issues binding legal determinations.

Run from the repository root with Kotlin and Java on PATH.

```sh
kotlinc billing/rights/src/main/kotlin billing/rights/src/test/kotlin -Werror -include-runtime -d rights-tests.jar
java -jar rights-tests.jar
```
