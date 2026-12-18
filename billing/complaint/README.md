# Complaint Copilot

Create an editable English or Hindi letter from selected differences in a confirmed Bill X-ray report. Give the recipient, user-selected account-scoped evidence and public attachment captions to ComplaintCopilot.draft. Local identifiers are for the host's evidence store. Inspect user-entered captions, edits and images for personal details before approval.

Draft.copy supports editing, removal of evidence and optional disclosure of the account number. Show Draft.preview, obtain user approval, then use Draft.approve for an immutable export snapshot. Every PNG preview must already be redacted and valid. Other documents are listed for separate attachment. The PDF is a draft for the user to share. Persist Tracking in the shared app, and record a submission only when the user provides an actual reference and date. Replace or cancel the host's scheduled reminder whenever Tracking changes. Recipient routing and follow-up dates are supplied by the caller.

The portable Kotlin source produces self-contained printable HTML. The desktop Kotlin adapter in src/jvm uses a local Chrome, Edge or Chromium executable to generate PDF bytes. Keep this source set desktop-only. The shared Android project can print the same approved HTML with its platform printing interface when available.

From the repository root, run with Kotlin/JVM and Java 17 on PATH:

```sh
kotlinc billing/tariff/src/main/kotlin billing/xray/src/main/kotlin billing/complaint/src/main/kotlin billing/complaint/src/jvm/kotlin billing/complaint/src/test/kotlin -Werror -include-runtime -d complaint-tests.jar
java -jar complaint-tests.jar
java -jar complaint-tests.jar "/path/to/chrome" exported-tests
python billing/complaint/verify_exports.py exported-tests
```

PDF inspection needs pypdf and Pillow. Install a Devanagari font for Hindi rendering. Inspect the rendered pages as well as the extracted text because text extraction can reorder or omit Hindi glyphs.
