"""Update the table of contents in Word (Windows, Microsoft Word and pywin32)."""
import argparse
from pathlib import Path
import win32com.client

here = Path(__file__).resolve().parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--pdf", action="store_true", help="also export the full report to PDF")
args = parser.parse_args()
path = here / "Avtoschool-coursework-Room.docx"
word = win32com.client.DispatchEx("Word.Application")
word.DisplayAlerts = 0
try:
    print("Opening Word document", flush=True)
    doc = word.Documents.Open(str(path))
    try:
        print("Updating table of contents", flush=True)
        toc = doc.TablesOfContents.Item(1)
        toc.Update()
        doc.Repaginate()
        toc.UpdatePageNumbers()
        doc.Save()
        if args.pdf:
            print("Exporting PDF", flush=True)
            doc.ExportAsFixedFormat(str(path.with_suffix(".pdf")), 17)
        print(toc.Range.Text.replace("\r", "\n").encode("ascii", "backslashreplace").decode("ascii"), flush=True)
    finally:
        doc.Close(0)
finally:
    word.Quit()
