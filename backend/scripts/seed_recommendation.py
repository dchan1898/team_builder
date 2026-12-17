#!/usr/bin/env python3
"""Explicit, offline synthetic recommendation fixtures; never run at app startup."""

import argparse
from datetime import datetime
from decimal import Decimal
import gzip
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

DATA_FILE = Path(__file__).resolve().parents[1] / "db/fixtures/ai-recommendation-v1.json"
PREFIX = "fixture-rec-v1-"
MARKER = "[SYNTHETIC_RECOMMENDATION_TEST_FIXTURE v1]"


def quoted(value):
    # Hex literals avoid SQL mode, backslash and Korean encoding differences.
    return "CONVERT(X'" + str(value).encode("utf-8").hex() + "' USING utf8mb4)"


def accounts(data):
    return [m for s in data["studies"] for m in s["members"]] + data["viewers"]


def load_data():
    data = json.loads(DATA_FILE.read_text(encoding="utf-8"))
    people = accounts(data)
    assert data["dataKind"] == "SYNTHETIC_RECOMMENDATION_TEST_FIXTURE"
    assert len(data["studies"]) == 10
    assert len({p["email"] for p in people}) == len(people)
    assert len({p["key"] for p in people}) == len(people)
    for person in people:
        assert person["email"].startswith(PREFIX) and person["email"].endswith("@example.invalid")
        assert person["stageId"] in data["stages"]
        assert 0 <= person["observedPosterior"] <= 1 and person["changeCount"] > 0
        prior = person["priorStagePosteriors"]
        assert set(prior) == set(data["stages"][:data["stages"].index(person["stageId"])])
        assert all(0 <= value <= 1 for value in prior.values())
    for study in data["studies"]:
        assert 2 <= len(study["members"]) == study["confirmedCount"] <= study["capacity"] <= 4
        assert study["topic"] == "파이썬 기초" and study["contents"].startswith(MARKER)
        assert study["members"][0]["membership"] == "HOST"
        assert all(m["membership"] == "ACCEPTED" for m in study["members"][1:])
        assert study["startTimeKst"] == "14:00" and study["durationMinutes"] == 60
    return data


def insert_if_missing(table, columns, values, condition):
    return (f"INSERT INTO {table} ({','.join(columns)}) SELECT {','.join(values)} "
            f"WHERE NOT EXISTS (SELECT 1 FROM {table} WHERE {condition});")


def generate_sql(data):
    lines = [
        "-- SYNTHETIC recommendation-v1: 10 studies / 30 test accounts.",
        "-- Public demo credentials only; not actual diagnosis or AI grading results.",
        "-- Back up your development DB; select the intended schema before running.",
        "-- Additive and repeatable for an unchanged fixture; no DELETE/TRUNCATE/DDL.",
        "SET NAMES utf8mb4;",
        "SET TRANSACTION ISOLATION LEVEL READ COMMITTED;",
        "START TRANSACTION;",
    ]
    user_vars = {}
    for index, person in enumerate(accounts(data)):
        uid = f"@fixture_user_{index}"
        user_vars[person["key"]] = uid
        email = quoted(person["email"])
        lines += [
            insert_if_missing("users", ["email", "password"],
                              [email, quoted(data["demoPasswordBcrypt"])], f"email={email}"),
            f"SET {uid}=(SELECT id FROM users WHERE email={email});",
            insert_if_missing("profile", ["user_id", "name", "university", "major", "desired_role",
                                           "tech_stack", "introduction", "availability", "profile_visibility"],
                              [uid, quoted(person["name"]), quoted(person["university"]), quoted("컴퓨터공학"),
                               quoted("스터디 참여"), quoted("Python"), quoted(MARKER + " 추천 검증 전용 모의 계정"),
                               quoted("테스트 일정에 참여 가능"), quoted("PUBLIC")], f"user_id={uid}"),
        ]
        stage = data["stages"].index(person["stageId"]) + 1
        target = Decimal(str(person["observedPosterior"]))
        changes = person["changeCount"]
        lines.append(insert_if_missing(
            "user_stage_states",
            ["user_id", "stage_order", "observed_posterior", "next_question_prior", "change_count", "answer_count", "parameter_version"],
            [uid, str(stage), str(target), str(target), str(changes), str(changes), quoted(data["syntheticParameterVersion"])],
            f"user_id={uid} AND stage_order={stage}"))
        # Earlier-stage probabilities are synthetic initial states, not new graded observations.
        for prior_stage, prior_pl in person["priorStagePosteriors"].items():
            prior_order = data["stages"].index(prior_stage) + 1
            lines.append(insert_if_missing(
                "user_stage_states",
                ["user_id", "stage_order", "observed_posterior", "next_question_prior", "change_count", "answer_count", "parameter_version"],
                [uid, str(prior_order), str(prior_pl), str(prior_pl), "0", "0", quoted(data["syntheticParameterVersion"])],
                f"user_id={uid} AND stage_order={prior_order}"))
        # Synthetic observations explain the fixture's counts, without creating
        # fake student assessment rounds, question approvals or graded answers.
        initial = Decimal("0.1")
        for number in range(1, changes + 1):
            previous = initial + (target - initial) * Decimal(number - 1) / changes
            current = initial + (target - initial) * Decimal(number) / changes
            attempt = quoted("fixture-recommendation-v1:" + person["key"])
            question = quoted(f"fixture-observation-{number:03}")
            lines.append(insert_if_missing(
                "learning_observations",
                ["user_id", "attempt_key", "question_id", "stage_order", "previous_observed_posterior",
                 "current_observed_posterior", "changed", "observed_at"],
                [uid, attempt, question, str(stage), str(previous), str(current), "b'1'", "UTC_TIMESTAMP(6)"],
                f"user_id={uid} AND attempt_key={attempt} AND question_id={question}"))
    for study in data["studies"]:
        pid = "@fixture_post_" + study["key"]
        host = user_vars[study["members"][0]["key"]]
        title = quoted(study["title"])
        condition = f"author_id={host} AND title={title}"
        start = f"DATE_ADD(DATE_ADD(UTC_DATE(),INTERVAL {study['startAfterDays']} DAY),INTERVAL 5 HOUR)"
        end = f"DATE_ADD({start},INTERVAL {study['durationMinutes']} MINUTE)"
        lines += [
            insert_if_missing("posts", ["author_id", "title", "contents", "date", "topic", "goal", "start_at", "end_at", "location", "capacity", "study_mode"],
                              [host, title, quoted(study["contents"]), "UTC_DATE()", quoted(study["topic"]),
                               quoted(study["goal"]), start, end, quoted(study["location"]),
                               str(study["capacity"]), quoted(study["studyMode"])], condition),
            f"SET {pid}=(SELECT id FROM posts WHERE {condition});",
        ]
        for tag in study["tags"]:
            lines.append(insert_if_missing("post_tags", ["post_id", "tags"], [pid, quoted(tag)],
                                           f"post_id={pid} AND tags={quoted(tag)}"))
        for member in study["members"][1:]:
            uid = user_vars[member["key"]]
            lines.append(insert_if_missing("study_applications", ["post_id", "applicant_id", "status", "created_at", "updated_at"],
                                           [pid, uid, quoted("ACCEPTED"), "UTC_TIMESTAMP(6)", "UTC_TIMESTAMP(6)"],
                                           f"post_id={pid} AND applicant_id={uid}"))
        highest = max(m["observedPosterior"] for m in study["members"])
        leaders = [m for m in study["members"] if m["observedPosterior"] == highest]
        if study["studyMode"] == "MENTOR_MENTEE" and len(leaders) == 1:
            for member in study["members"]:
                uid = user_vars[member["key"]]
                role = "MENTOR" if member["key"] == leaders[0]["key"] else "MENTEE"
                lines.append(insert_if_missing("study_role_assignments", ["post_id", "user_id", "role"],
                                               [pid, uid, quoted(role)], f"post_id={pid} AND user_id={uid}"))
    lines += ["COMMIT;", "-- Done. Sign in with a viewer account to inspect the real recommendation API."]
    return "\n".join(lines) + "\n"


def local_database():
    import local_mysql
    local_mysql.check_resources()
    local_mysql.check_schema()
    return local_mysql


def backup_local(local):
    folder = local.CONFIG / "backups"
    folder.mkdir(parents=True, exist_ok=True, mode=0o700)
    path = folder / ("before-recommendation-fixtures-" + datetime.now().strftime("%Y%m%d-%H%M%S")
                     + "-" + secrets.token_hex(3) + ".sql.gz")
    command = ('MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --protocol=TCP --host=127.0.0.1 '
               '--ssl-mode=REQUIRED --user="$MYSQL_USER" --single-transaction --no-tablespaces '
               '--set-gtid-purged=OFF --column-statistics=0 --databases "$MYSQL_DATABASE"')
    result = local.compose("exec", "-T", "mysql", "sh", "-c", command, capture_output=True)
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "wb") as output:
        with gzip.GzipFile(fileobj=output, mode="wb") as zipped:
            zipped.write(result.stdout)
    print("기존 DB 백업:", path)


def verify_local(local, data):
    for study in data["studies"]:
        rows = local.sql(
            "SELECT p.id,p.capacity,1+(SELECT COUNT(*) FROM study_applications a "
            "WHERE a.post_id=p.id AND a.status='ACCEPTED'),p.start_at>UTC_TIMESTAMP() "
            "FROM posts p JOIN users u ON u.id=p.author_id "
            f"WHERE u.email={quoted(study['members'][0]['email'])} AND p.title={quoted(study['title'])};"
        ).splitlines()
        assert len(rows) == 1, "중복 또는 누락 모집글: " + study["key"]
        _, capacity, confirmed, future = rows[0].split("\t")
        assert (int(capacity), int(confirmed), future) == (study["capacity"], study["confirmedCount"], "1"), study["key"]
    emails = ",".join(quoted(p["email"]) for p in accounts(data))
    rows = local.sql("SELECT u.email,s.stage_order,s.observed_posterior,s.change_count,s.answer_count,"
                     "s.parameter_version,(SELECT COUNT(*) FROM learning_observations o WHERE o.user_id=u.id "
                     "AND o.stage_order=s.stage_order AND o.attempt_key LIKE 'fixture-recommendation-v1:%') "
                     "FROM users u JOIN user_stage_states s ON s.user_id=u.id "
                     f"WHERE u.email IN ({emails});").splitlines()
    states = {(r.split("\t")[0], int(r.split("\t")[1])): r.split("\t")[2:] for r in rows}
    expected_rows = sum(1 + len(person["priorStagePosteriors"]) for person in accounts(data))
    assert len(rows) == len(states) == expected_rows
    for person in accounts(data):
        probabilities = {**person["priorStagePosteriors"], person["stageId"]: person["observedPosterior"]}
        for stage_id, expected in probabilities.items():
            stage = data["stages"].index(stage_id) + 1
            probability, changes, answers, version, observations = states[(person["email"], stage)]
            count = person["changeCount"] if stage_id == person["stageId"] else 0
            assert abs(float(probability) - expected) < 1e-9
            assert int(changes) == int(answers) == int(observations) == count
            assert version == data["syntheticParameterVersion"]
    print("PASS: 모집글 10개, 모의 계정 30개, 도달 단계별 학습 상태 및 원래 관측 횟수")


def verify_api(base_url, data):
    parsed = urllib.parse.urlsplit(base_url)
    if parsed.scheme != "http" or parsed.hostname not in ("localhost", "127.0.0.1", "::1") or parsed.path not in ("", "/"):
        raise ValueError("API 검증 주소는 로컬 백엔드 http://localhost:<포트>를 사용하세요.")
    def client_for(person):
        client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        request(client, "/api/auth/login", {"email": person["email"], "password": data["demoPassword"]})
        return client
    def request(client, path, body=None):
        encoded = None if body is None else json.dumps(body).encode()
        headers = {"Content-Type": "application/json"}
        if body is not None:
            token = request(client, "/api/auth/csrf")
            headers[token["headerName"]] = token["token"]
        req = urllib.request.Request(base_url.rstrip("/") + path, data=encoded, headers=headers)
        try:
            with client.open(req, timeout=30) as response:
                raw = response.read()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as error:
            if error.code == 403 and path == "/api/auth/login":
                raise RuntimeError("학교 이메일 인증 적용 후 모의 계정은 로그인할 수 없습니다. "
                                   "JSON 계산 입력을 사용하거나 학교 인증 계정으로 통합 테스트하세요.") from None
            raise
    viewer = client_for(data["viewers"][0])
    posts = request(viewer, "/api/posts")
    ids = {}
    for study in data["studies"]:
        matches = [p for p in posts if p["title"] == study["title"] and p["author"] == study["members"][0]["email"]]
        assert len(matches) == 1, study["key"]
        post = request(viewer, "/api/posts/" + str(matches[0]["id"]))
        assert post["confirmedCount"] == study["confirmedCount"] and post["capacity"] == study["capacity"]
        assert post["recruitmentStatus"] == ("FULL" if study["confirmedCount"] == study["capacity"] else "OPEN")
        assert post["topic"] == "파이썬 기초" and post["studyMode"] == study["studyMode"]
        leaders = [m for m in study["members"] if m["observedPosterior"] == max(x["observedPosterior"] for x in study["members"])]
        assert len(post["mentorCandidateUserIds"]) == len(leaders)
        if study["studyMode"] == "MENTOR_MENTEE" and len(leaders) == 1:
            assert list(post["roles"].values()).count("MENTOR") == 1
            assert len(post["roles"]) == study["confirmedCount"]
        else:
            assert post["roles"] == {}
        ids[study["key"]] = post["id"]
    fixture_ids = set(ids.values())
    print("PASS: 실제 게시글 API의 모의 모집글 10개·참여 인원·모집 상태·멘토 후보/역할")
    for person in data["viewers"]:
        client = client_for(person)
        reached = data["stages"][:data["stages"].index(person["stageId"]) + 1]
        catalog = request(client, "/api/diagnoses/catalog")
        assert [s["stageId"] for s in catalog if s["levelUnlocked"]] == reached
        default = request(client, "/api/recommendations/me")
        assert default["basisStage"] == person["stageId"] and default["unlockedStages"] == reached
        for stage in reached:
            recommendations = request(client, "/api/recommendations/me?stage=" + stage)
            assert recommendations["basisStage"] == stage and recommendations["unlockedStages"] == reached
            for kind in ("level", "mentor", "topic"):
                section = recommendations[kind]
                expected_groups = [s for s in data["studies"] if kind == "topic" or all(
                    stage == m["stageId"] or stage in m["priorStagePosteriors"] for m in s["members"])]
                assert section["status"] == "AVAILABLE" if expected_groups else section["items"] == []
                fixtures = [p for p in section["items"] if p["postId"] in fixture_ids]
                assert {p["postId"] for p in fixtures} == {ids[s["key"]] for s in expected_groups}
                assert len(fixtures) == len(expected_groups)
                if stage == person["stageId"] and fixtures:
                    assert fixtures[0]["postId"] == ids[data["expectedFirstFixtureByViewer"][stage][kind]]
                assert all(p["reason"] and p["reasonCodes"] for p in fixtures)
        for stage in data["stages"][len(reached):]:
            try:
                request(client, "/api/recommendations/me?stage=" + stage)
            except urllib.error.HTTPError as error:
                assert error.code == 403
            else:
                raise AssertionError("Locked stage accepted: " + stage)
        assert request(client, "/api/diagnoses/me") == [], "모의 학습 상태를 실제 응시 기록으로 만들지 않습니다."
        print("PASS:", person["stageId"], "해금 단계, 기본 P(L) 기준, 선택 단계별 후보와 잠긴 단계 거부")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--apply-local", action="store_true", help="Docker 로컬 DB 백업 후 모의 데이터 추가")
    action.add_argument("--verify-local", action="store_true", help="Docker 로컬 DB의 입력 결과 확인")
    action.add_argument("--verify-api", metavar="URL", help="실행 중인 로컬 백엔드 API 확인")
    action.add_argument("--write-sql", type=Path, help="직접 구성한 MySQL용 SQL 내보내기 (새 파일)")
    args = parser.parse_args()
    data = load_data()
    if args.write_sql:
        with args.write_sql.open("x", encoding="utf-8") as output:
            output.write(generate_sql(data))
        print("SQL 파일 생성:", args.write_sql)
    elif args.apply_local:
        local = local_database()
        # Refuse collisions rather than taking over existing accounts.
        emails = ",".join(quoted(p["email"]) for p in accounts(data))
        conflicts = local.sql(f"SELECT COUNT(*) FROM users WHERE email IN ({emails}) "
                              f"AND password<>{quoted(data['demoPasswordBcrypt'])};").strip()
        if conflicts != "0":
            raise RuntimeError("동일 이메일의 다른 계정이 있습니다. 기존 계정을 덮어쓰지 않습니다.")
        backup_local(local)
        local.sql(generate_sql(data))
        verify_local(local, data)
    elif args.verify_local:
        verify_local(local_database(), data)
    elif args.verify_api:
        verify_api(args.verify_api, data)
    else:
        print("SYNTHETIC 추천 테스트 데이터: 모임 10개 / 계정 30개 / 실제 AI 호출 없음")
        for study in data["studies"]:
            print(f"{study['key']}  {study['confirmedCount']}/{study['capacity']}명  {study['studyMode']}  {study['title']}")
        print("미리보기만 수행했습니다. 입력: --apply-local / SQL 생성: --write-sql <새 파일>")


if __name__ == "__main__":
    try:
        main()
    except (AssertionError, OSError, ValueError, RuntimeError, subprocess.CalledProcessError, urllib.error.URLError) as error:
        print("실패:", str(error) or "테스트 데이터 검증 조건을 확인하세요.", file=sys.stderr)
        sys.exit(1)
