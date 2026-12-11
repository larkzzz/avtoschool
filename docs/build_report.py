"""Build a full or text-only DOCX for the local Room application."""
import argparse
import json
from pathlib import Path
import re
import textwrap

from docx import Document
from docx.enum.style import WD_STYLE_TYPE
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.opc.constants import RELATIONSHIP_TYPE as RT
from docx.shared import Cm, Pt, RGBColor

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--text-only", action="store_true", help="omit the title, contents, figures, bibliography and appendices")
text_only = parser.parse_args().text_only
doc = Document()
sec = doc.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.left_margin, sec.right_margin = Cm(3), Cm(2)
sec.top_margin = sec.bottom_margin = Cm(2)
sec.footer_distance = Cm(1)
sec.different_first_page_header_footer = not text_only
doc.core_properties.title = "Разработка мобильного приложения корпоративной информационной системы «Автошкола»"
doc.core_properties.subject = "Курсовая работа: Android, Kotlin, Jetpack Room и SQLite"
doc.core_properties.author = ""


def make_style(name, size=14, bold=False):
    style = doc.styles[name] if name in doc.styles else doc.styles.add_style(name, WD_STYLE_TYPE.PARAGRAPH)
    style.font.name, style.font.size = "Times New Roman", Pt(size)
    fonts = style.element.get_or_add_rPr().find(qn("w:rFonts"))
    for key in tuple(fonts.attrib):
        if key.lower().endswith("theme"):
            del fonts.attrib[key]
    style.font.bold, style.font.italic = bold, False
    style.font.color.rgb = RGBColor(0, 0, 0)
    style.paragraph_format.space_after = Pt(0)
    style.paragraph_format.space_before = Pt(0)
    style.paragraph_format.line_spacing = 1.5
    style.paragraph_format.widow_control = True
    style.paragraph_format.first_line_indent = Cm(0)
    lang = OxmlElement("w:lang")
    lang.set(qn("w:val"), "ru-RU")
    style.element.get_or_add_rPr().append(lang)
    return style


normal = make_style("Normal")
normal.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
normal.paragraph_format.first_line_indent = Cm(1.25)
for name, size in (("Heading 1", 14), ("Heading 2", 14), ("Course Heading", 14)):
    style = make_style(name, size, True)
    style.paragraph_format.keep_with_next = True
    style.paragraph_format.space_before = Pt(12)
    style.paragraph_format.space_after = Pt(8)
for name in ("Course Flat", "Course Table", "Course Code", "Course Caption", "Course Ref", "Course Figure"):
    make_style(name, {"Course Table": 11, "Course Code": 9}.get(name, 14), name == "Course Caption")
for name in ("Course Table", "Course Code", "Course Figure"):
    doc.styles[name].paragraph_format.line_spacing = 1
doc.styles["Course Code"].font.name = "Consolas"
doc.styles["Course Ref"].paragraph_format.space_after = Pt(5)
doc.styles["Course Caption"].paragraph_format.alignment = WD_ALIGN_PARAGRAPH.CENTER
doc.styles["Course Caption"].paragraph_format.space_after = Pt(8)
for name in ("TOC 1", "TOC 2"):
    style = make_style(name)
    style.paragraph_format.left_indent = Cm(0.7 if name.endswith("2") else 0)
    style.paragraph_format.space_after = Pt(4)
make_style("Footer")


def field(paragraph, code, placeholder=None):
    first = OxmlElement("w:fldChar")
    first.set(qn("w:fldCharType"), "begin")
    instruction = OxmlElement("w:instrText")
    instruction.set(qn("xml:space"), "preserve")
    instruction.text = f" {code} "
    paragraph.add_run()._r.append(first)
    paragraph.add_run()._r.append(instruction)
    if placeholder is not None:
        separator = OxmlElement("w:fldChar")
        separator.set(qn("w:fldCharType"), "separate")
        paragraph.add_run()._r.append(separator)
        paragraph.add_run(placeholder)
    last = OxmlElement("w:fldChar")
    last.set(qn("w:fldCharType"), "end")
    paragraph.add_run()._r.append(last)


footer = sec.footer.paragraphs[0]
footer.alignment = WD_ALIGN_PARAGRAPH.CENTER
field(footer, "PAGE", "2")


def flat(text="", center=False, after=0, bold=False, before=0):
    p = doc.add_paragraph(style="Course Flat")
    p.add_run(text).bold = bold
    p.paragraph_format.space_after = Pt(after)
    p.paragraph_format.space_before = Pt(before)
    if center:
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    return p


if not text_only:
    flat("УЧРЕЖДЕНИЕ ВЫСШЕГО ОБРАЗОВАНИЯ", True)
    flat("«УНИВЕРСИТЕТ УПРАВЛЕНИЯ «ТИСБИ»", True, after=8)
    flat("Факультет «Информационные технологии»", True)
    flat("Кафедра информационных технологий", True, after=8)
    flat("КУРСОВАЯ РАБОТА", True, before=95, after=10, bold=True)
    flat("по дисциплине «Разработка корпоративных информационных систем»", True, after=14)
    flat("Разработка мобильного приложения корпоративной информационной системы «Автошкола»",
         True, after=42, bold=True)
    for line in ("Выполнил: Рукавишников Никита", "Группа: П-311", "Руководитель: [ФИО преподавателя]"):
        p = flat(line, after=5)
        p.paragraph_format.left_indent = Cm(7.3)
    flat("Казань — 2026", True, before=64)
    doc.add_page_break()
    doc.add_paragraph("Содержание", style="Course Heading").alignment = WD_ALIGN_PARAGRAPH.CENTER
    toc = doc.add_paragraph(style="Course Flat")
    field(toc, r'TOC \o "1-2" \h \z', "Откройте документ в Word и обновите оглавление.")

number_figure = 0
number_table = 0


def chapter(text, new_page=False, sub=False):
    p = doc.add_heading(text, level=2 if sub else 1)
    p.paragraph_format.page_break_before = new_page
    return p


def figure(data):
    global number_figure
    image, caption, w, h = data.split("|")
    from PIL import Image
    files = [HERE / f for f in image.split(",")]
    p = doc.add_paragraph(style="Course Figure")
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(7)
    p.paragraph_format.keep_with_next = True
    for index, file in enumerate(files):
        if index:
            p.add_run("     ")
        with Image.open(file) as im:
            width = min(float(w), float(h) * im.width / im.height)
        p.add_run().add_picture(str(file), width=Cm(width))
    number_figure += 1
    doc.add_paragraph(f"Рисунок {number_figure} — {caption}", style="Course Caption")


def table(title, cells):
    global number_table
    number_table += 1
    number = flat(f"Таблица {number_table}", before=6)
    number.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    number.paragraph_format.keep_with_next = True
    p = flat(title, center=True, after=4, bold=True)
    p.paragraph_format.keep_with_next = True
    grid = doc.add_table(rows=0, cols=len(cells[0]))
    grid.style, grid.alignment = "Table Grid", WD_TABLE_ALIGNMENT.CENTER
    for ix, data in enumerate(cells):
        row = grid.add_row()
        props = row._tr.get_or_add_trPr()
        props.append(OxmlElement("w:cantSplit"))
        if not ix:
            props.append(OxmlElement("w:tblHeader"))
        for c, text in zip(row.cells, data, strict=True):
            c.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            p = c.paragraphs[0]
            p.style = doc.styles["Course Table"]
            p.add_run(text).bold = ix == 0
    flat().paragraph_format.line_spacing = 0.45


def reference(text):
    citation, link, access = re.fullmatch(r"(.*?) URL: (\S+) \(дата обращения: (.*?)\)\.", text).groups()
    p = doc.add_paragraph(citation + " URL: ", style="Course Ref")
    hyperlink = OxmlElement("w:hyperlink")
    hyperlink.set(qn("r:id"), p.part.relate_to(link, RT.HYPERLINK, is_external=True))
    run = OxmlElement("w:r")
    word = OxmlElement("w:t")
    word.text = link
    run.append(word)
    hyperlink.append(run)
    p._p.append(hyperlink)
    p.add_run(f" (обращение: {access}).")


content = (HERE / "room_content.md").read_text(encoding="utf-8")
for block in re.split(r"\n\s*\n", content.strip()):
    if text_only and block == "# Список литературы":
        break
    if block.startswith("# "):
        chapter(block[2:], new_page=not text_only)
    elif block.startswith("## "):
        chapter(block[3:], sub=True)
    elif block.startswith("@figure "):
        if not text_only:
            figure(block[8:])
    elif block.startswith("@table "):
        title, *rows = block.splitlines()
        table(title[7:], [[field.strip() for field in row.split("|")] for row in rows])
    elif block.startswith("@break"):
        doc.add_page_break()
    elif block.startswith("@ref "):
        reference(block[5:])
    else:
        doc.add_paragraph(re.sub(r"`([^`]+)`", r"\1", " ".join(block.splitlines())))


def listing(path, intro, start=1, end=None):
    flat(intro, before=8, after=4, bold=True).paragraph_format.keep_with_next = True
    p = doc.add_paragraph(path, style="Course Table")
    p.paragraph_format.keep_with_next = True
    code = (ROOT / path).read_text(encoding="utf-8").splitlines()[start - 1:end]
    for line in code:
        for fragment in textwrap.wrap(line.expandtabs(4), width=100, replace_whitespace=False,
                                      drop_whitespace=False, subsequent_indent="    ") or [""]:
            doc.add_paragraph(fragment, style="Course Code")


if not text_only:
    data_dir = "app/src/main/kotlin/ru/avtoschool/app/data"
    chapter("Приложение 1. SQL-запросы на создание таблиц БД", new_page=True)
    doc.add_paragraph("Операторы создания таблиц и индексов извлечены из схемы Room версии 4. Затем приведены три SQL-триггера, которые приложение устанавливает при создании базы или при переходе с версии 3 на 4.")
    schema = ROOT / "app/schemas/ru.avtoschool.app.data.SchoolDatabase/4.json"
    for entity in json.loads(schema.read_text(encoding="utf-8"))["database"]["entities"]:
        name = entity["tableName"]
        flat(name, before=8, bold=True).paragraph_format.keep_with_next = True
        for definition in [entity, *entity.get("indices", [])]:
            sql = definition["createSql"].replace("${TABLE_NAME}", name).replace("`", "")
            doc.add_paragraph(sql.replace(", ", ",\n    ") + ";", style="Course Code")
    flat("Триггеры ограничения вместимости", before=8, bold=True).paragraph_format.keep_with_next = True
    trigger_source = (ROOT / data_dir / "GroupCapacityTriggers.kt").read_text(encoding="utf-8")
    for sql in re.findall(r'db\.execSQL\("""(.*?)"""\.trimIndent\(\)\)', trigger_source, re.S):
        doc.add_paragraph(textwrap.dedent(sql).strip() + ";", style="Course Code")
    chapter("Приложение 2. Исходные тексты программы с комментариями", new_page=True)
    listing(f"{data_dir}/SchoolDatabase.kt", "Листинг 1 — Открытие файла и регистрация миграций")
    listing(f"{data_dir}/StudentEntity.kt", "Листинг 2 — Отображение карточки на строку SQLite")
    listing(f"{data_dir}/SchoolDao.kt", "Листинг 3 — Чтение реестров, проверка ссылок и запись")
    listing(f"{data_dir}/SchoolRepository.kt", "Листинг 4 — Проверка, запись и чтение в одной транзакции", 89, 100)
    listing(f"{data_dir}/SchoolRepository.kt", "Листинг 5 — Сравнение категорий и интервалов времени", 168, 211)
suffix = "antiplagiat" if text_only else "Room"
doc.save(HERE / f"Avtoschool-coursework-{suffix}.docx")
