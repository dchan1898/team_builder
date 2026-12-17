import tempfile
import unittest
import zipfile
from pathlib import Path
from sys import path

path.insert(0, str(Path(__file__).resolve().parents[1]))
from converters.import_short_answer_excel import import_rules


HEADERS = ["개념 ID", "문항 ID", "난이도", "서술형 유형", "문제 전문",
           "모범답안 전문", "필수 단어 포함", "필수 평가 요소"]


def make_xlsx(path: Path, first_keywords="EXACT", duplicate=False):
    """Small, standard inline-string XLSX for a dependency-free fixture."""
    import xml.sax.saxutils
    data_rows = {
        4: HEADERS,
        7: ["PY-BAS-01", "S01", "EASY", "SHORT_CODE", "문제1",
            "score = 85", first_keywords, "대입; 정수 85"],
        8: ["", "S01" if duplicate else "S02", "EASY", "SHORT_EXPLAIN",
            "문제2", "int는 정수이다", "int; 정수", "정수 의미; 자료형 개념"]
    }
    lines = ['<?xml version="1.0" encoding="UTF-8"?>',
             '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>']
    for r, values in data_rows.items():
        lines.append(f'<row r="{r}">')
        for i, value in enumerate(values):
            c = chr(ord("A") + i)
            escaped = xml.sax.saxutils.escape(str(value))
            lines.append(f'<c r="{c}{r}" t="inlineStr"><is><t>{escaped}</t></is></c>')
        lines.append('</row>')
    lines.append('</sheetData></worksheet>')
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("xl/worksheets/sheet1.xml", "".join(lines))


class ExcelRuleImportTest(unittest.TestCase):
    def test_excel_G_EXACT_and_G_H_semantic_rules(self):
        with tempfile.TemporaryDirectory() as d:
            file = Path(d) / "test.xlsx"
            make_xlsx(file)
            data = import_rules(file)
            self.assertEqual(2, len(data["questions"]))
            self.assertEqual("DRAFT", data["approvalStatus"])
            first = data["questions"]["PY-BAS-01/S01"]
            second = data["questions"]["PY-BAS-01/S02"]
            self.assertEqual("EXACT", first["ANSWER_RULE"]["mode"])
            self.assertEqual("AI_REVIEW", second["ANSWER_RULE"]["mode"])
            self.assertEqual(["int", "정수"], second["ANSWER_RULE"]["requiredKeywords"])
            self.assertEqual(["정수 의미", "자료형 개념"],
                             second["ANSWER_RULE"]["requiredEvaluationElements"])
            self.assertEqual("BASIC", second["stageId"])
            self.assertEqual("PY-BAS-01", second["conceptId"])

    def test_duplicate_id_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            file = Path(d) / "test.xlsx"
            make_xlsx(file, duplicate=True)
            with self.assertRaisesRegex(ValueError, "duplicated question ID"):
                import_rules(file)

    def test_missing_excel_keyword_column_fails(self):
        with tempfile.TemporaryDirectory() as d:
            file = Path(d) / "test.xlsx"
            make_xlsx(file, first_keywords="")
            with self.assertRaisesRegex(ValueError, "missing E/F/G/H"):
                import_rules(file)


if __name__ == "__main__":
    unittest.main()
