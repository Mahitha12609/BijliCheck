"""Inspect files produced by ComplaintTest. Requires pypdf and Pillow."""
from pathlib import Path
import sys
from pypdf import PdfReader

for language in ("ENGLISH", "HINDI"):
    pdf = PdfReader(Path(sys.argv[1]) / (language + ".pdf"))
    assert len(pdf.pages) >= 2
    pages = [page.extract_text() for page in pdf.pages]
    text = "\n".join(pages)
    assert all(value in text for value in ("180", "150", "2026-09-01", "2026-09-30",
                                            "END-REVIEW", "Edited request", "September electricity bill"))
    assert all(value not in text for value in ("EXCLUDED-EVIDENCE", "PRIVATE-ACCOUNT", "PRIVATE-METER", "private/photo"))
    assert "END-REVIEW" in pages[-1]
    assert any(len(page.images) for page in pdf.pages)
    assert all(p.strip() for p in pages)
    if language == "HINDI":
        assert any("\u0900" <= c <= "\u097f" for c in text)
    print(language, len(pages), "pages, content and evidence checks passed")
