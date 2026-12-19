# Integrated UI review

This reconciles the independent pre-merge review of feature/guided-investigation with the final source. Its old build numbers, camera launch, stub and sample assumptions do not describe this APK. See the [validation report](FINAL_INTEGRATION_REPORT.md) for execution evidence.

| Original concern | Integrated finding and disposition |
|---|---|
| P0.1 Uncertain idle blinking | TruthTest.checkOff rejects UNSURE and SHAKY. Only STEADY can reach BLINKING, including a guard for contradictory NONE counts. SavedRecords checks timing before reusing old screenings. Letter selections are explicit. |
| P0.2 Cross-meter tests | Letter.points and guidedInput apply SavedTest.belongsTo using a known normalized serial and inclusive bill dates. Standalone complaints require an unambiguous meter. HomeUsage also checks the pricing bill against the readings. |
| P0.3 Overconfident headline | BillOutcome prioritises discrepancies, questions and incomplete checks. The all-match heading refers only to checked items. Matched and unchecked counts are visible. |
| P0.4 Tariff uncertainty | BillXray flags provisional comparisons for review. BillCheck already leaves tiny provisional differences unchecked. HomeUsage already excludes unresolved pricing issues from money. Slab alerts now check the unit just above each boundary. The UI explains units-only estimates. No rate was changed. |
| P0.5 Stub | InvestigationPreview is absent. The two languages use one BillInvestigation implementation. Sample data supply inputs only. |
| P0.6 Device validation | Open. Instrumentation compiled. Use the [phone checklist](DEVICE_TEST_CHECKLIST.md) before claiming a live demonstration. |
| Manual entries | SavedRecords now writes typed observations separately. Records lists them and guided selection requires a matching meter. Letter.points rejects them as photo proof. |
| Investigation retention | Answers and findings remain transient except for explicitly saved appliance details. Reuse saved inputs and recompute. Standalone report archives and export remain deferred. |
| Import size | Gallery.copyGallery counts actual streamed bytes, refuses more than 200 MiB and the caller cleans partial files. |
| Complaint route | Real cases with strong eligible evidence expose Complaint letter on step six. No automatic preselection or submission. |
| Home and forms | Home exposes all tools. BillForm adapts image height to screen and keyboard, explains load and MF and keeps required fields. Incomplete history can be skipped. |
| Savings and screening wording | Combined savings are conditional. A high screening suggests a follow-up. Neither a diagnosis nor an estimate is a certificate. |

Run a device check for Hindi rendering, font scaling, touch targets, keyboard insets, cancellation and TalkBack. Existing media can retain metadata. No new voice, regional OCR, cloud sharing, destructive data controls or tariff assumptions were introduced.
