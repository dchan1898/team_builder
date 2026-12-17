"""Read the dedicated short-answer XLSX using only Python's standard library.

Source: '서술형_ANSWER_RULE', row 4:
A concept ID, B question ID, C difficulty, D short-answer kind,
E prompt, F canonical answer, G '필수 단어 포함', H '필수 평가 요소'.

Output is a LOSSLESS GRADING SIDECAR, not a fully approved question JSON:
the source has no explanation/approval signature. No source workbook is edited.
"""
from __future__ import annotations

import argparse
import json
import re
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

MAIN = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
ID_PATTERN = re.compile(r"PY-(BAS|BEG|INT|ADV)-[0-9]{2}")
STAGES = {"BAS": "BASIC", "BEG": "BEGINNER",
          "INT": "INTERMEDIATE", "ADV": "ADVANCED"}


def _cell_text(cell: ET.Element, strings: list[str]) -> str:
    kind = cell.get("t")
    value = cell.find(f"{MAIN}v")
    if kind == "inlineStr":
        return "".join(t.text or "" for t in cell.findall(f".//{MAIN}t"))
    if value is None:
        return ""
    if kind == "s":
        return strings[int(value.text or "0")]
    return value.text or ""


def _worksheet_rows(path: Path):
    with zipfile.ZipFile(path) as archive:
        names = set(archive.namelist())
        strings = []
        if "xl/sharedStrings.xml" in names:
            shared = ET.fromstring(archive.read("xl/sharedStrings.xml"))
            strings = ["".join(x.text or "" for x in item.findall(f".//{MAIN}t"))
                       for item in shared.findall(f"{MAIN}si")]
        if "xl/worksheets/sheet1.xml" not in names:
            raise ValueError("expected first worksheet not found")
        sheet = ET.fromstring(archive.read("xl/worksheets/sheet1.xml"))
        for row in sheet.findall(f".//{MAIN}sheetData/{MAIN}row"):
            cells = {}
            for c in row.findall(f"{MAIN}c"):
                ref = c.get("r", "")
                col = re.match(r"[A-Z]+", ref)
                if col:
                    cells[col.group()] = _cell_text(c, strings)
            yield int(row.get("r", "0")), cells


def _split(raw: str) -> list[str]:
    return [item.strip() for item in raw.split(";") if item.strip()]


def import_rules(path: Path) -> dict:
    items = {}
    concept = None
    headers = None
    for row_num, row in _worksheet_rows(path):
        if row_num == 4:
            headers = [row.get(c, "").strip() for c in "ABCDEFGH"]
            if headers != ["개념 ID", "문항 ID", "난이도", "서술형 유형",
                           "문제 전문", "모범답안 전문", "필수 단어 포함", "필수 평가 요소"]:
                raise ValueError(f"unexpected source headers: {headers}")
        candidate = row.get("A", "").strip()
        if ID_PATTERN.fullmatch(candidate):
            concept = candidate
        local_id = row.get("B", "").strip()
        if not re.fullmatch(r"S[0-9]{2,}", local_id):
            continue
        if concept is None:
            raise ValueError(f"row {row_num}: concept ID missing")
        # Keep the Excel S01 source identity separate from question JSON IDs:
        # Q-PY-BAS-01-001 is the imported objective question M01.
        source_key = f"{concept}/{local_id}"
        if source_key in items:
            raise ValueError(f"row {row_num}: duplicated question ID {source_key}")
        prompt = row.get("E", "").strip()
        answer = row.get("F", "").strip()
        keyword_text = row.get("G", "").strip()
        elements = _split(row.get("H", ""))
        if not prompt or not answer or not keyword_text or not elements:
            raise ValueError(f"row {row_num}: missing E/F/G/H grading domain")
        if keyword_text == "EXACT":
            rule = {"mode": "EXACT"}
        else:
            keywords = _split(keyword_text)
            if not keywords:
                raise ValueError(f"row {row_num}: empty keywords")
            rule = {"mode": "AI_REVIEW", "requiredKeywords": keywords,
                    "requiredEvaluationElements": elements}
        items[source_key] = {
            "sourceQuestionId": local_id, "conceptId": concept,
            "stageId": STAGES[concept.split("-")[1]],
            "difficulty": row.get("C", "").strip(),
            "shortAnswerKind": row.get("D", "").strip(),
            "stem": prompt, "answer": answer,
            "ANSWER_RULE": rule, "sourceRow": row_num
        }
    if headers is None or not items:
        raise ValueError("no valid short-answer questions found")
    return {"schemaVersion": "5.0.0", "sourceType": "SHORT_ANSWER_EXCEL",
            "approvalStatus": "DRAFT", "questions": items}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("xlsx", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    data = import_rules(args.xlsx)
    if args.output.exists():
        raise SystemExit("output already exists; refusing overwrite")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n",
                           encoding="utf-8")
    print(f"read={len(data['questions'])} draft-only grading rules; output={args.output}")


if __name__ == "__main__":
    main()
