#!/usr/bin/env python3
"""Run a persistent local development DB without storing passwords in Git."""

import argparse
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys

BACKEND = Path(__file__).resolve().parents[1]
CONFIG = Path(os.environ.get(
    "CAPSTONE_LOCAL_CONFIG_DIR", Path.home() / ".config/capstone-team-builder"
)).expanduser()
CONTAINER_ENV = CONFIG / "mysql-container.env"
BACKEND_ENV = CONFIG / "backend-mysql.env"
CONTAINER = "capstone-study-mysql"
VOLUME = "capstone-study-mysql-data"
BASE_MIGRATIONS = ("000-baseline.sql", "001-learning-diagnosis.sql",
                   "002-ai-diagnosis-integration.sql")
LIVE_MIGRATION = "004-live-assessment-selection-seed.sql"
AUTH_MIGRATION = "005-school-email-auth.sql"
MIGRATIONS = (*BASE_MIGRATIONS, LIVE_MIGRATION, AUTH_MIGRATION)


def run(args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def read_env(path):
    if not path.is_file():
        raise RuntimeError("먼저 setup을 실행하세요: " + str(path))
    return dict(line.split("=", 1) for line in path.read_text().splitlines()
                if line and not line.startswith("#"))


def private_env(path, values):
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "w") as output:
        output.write("".join(f"{key}={value}\n" for key, value in values.items()))


def check_resources():
    run(["docker", "info", "--format", "{{.ServerVersion}}"],
        stdout=subprocess.DEVNULL)
    for kind, name, field in (
        ("container", CONTAINER, ".Config.Labels"),
        ("volume", VOLUME, ".Labels"),
    ):
        found = subprocess.run(
            ["docker", kind, "inspect", "--format",
             '{{index ' + field + ' "com.capstone.project"}}', name],
            capture_output=True, text=True,
        )
        if found.returncode == 0 and found.stdout.strip() != "team_builder":
            raise RuntimeError(f"기존 {name}은 이 프로젝트 리소스가 아닙니다.")
        if found.returncode == 0 and not CONTAINER_ENV.exists():
            raise RuntimeError("기존 DB의 비밀번호 설정 파일이 없습니다. 새 비밀번호로 덮어쓰지 않습니다.")


def compose(*arguments, **kwargs):
    environment = os.environ.copy()
    environment["CAPSTONE_MYSQL_ENV_FILE"] = str(CONTAINER_ENV)
    environment["CAPSTONE_MYSQL_PORT"] = read_env(BACKEND_ENV)["CAPSTONE_DB_PORT"]
    return run(["docker", "compose", "-f", str(BACKEND / "compose.mysql.yml"),
                *arguments], env=environment, **kwargs)


def sql(statement):
    return compose(
        "exec", "-T", "mysql", "sh", "-c",
        'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --protocol=TCP --host=127.0.0.1 '
        '--ssl-mode=REQUIRED --default-character-set=utf8mb4 '
        '--user="$MYSQL_USER" --database="$MYSQL_DATABASE" '
        '--batch --skip-column-names',
        input=statement, text=True, capture_output=True,
    ).stdout


def check_schema(names=MIGRATIONS):
    actual = dict(line.split("\t") for line in sql(
        "SELECT version, content_sha256 FROM capstone_schema_migrations;"
    ).splitlines())
    for name in names:
        expected = hashlib.sha256((BACKEND / "db/mysql" / name).read_bytes()).hexdigest()
        if actual.get(name) != expected:
            raise RuntimeError(f"{name}의 적용 이력이 현재 파일과 다릅니다. 기존 DB의 변경 절차를 확인하세요.")


def migrate():
    check_resources()
    check_schema(BASE_MIGRATIONS)
    digest = hashlib.sha256((BACKEND / "db/mysql" / LIVE_MIGRATION).read_bytes()).hexdigest()
    recorded = sql("SELECT content_sha256 FROM capstone_schema_migrations "
                   f"WHERE version = '{LIVE_MIGRATION}';").strip()
    if recorded and recorded != digest:
        raise RuntimeError("004의 적용 이력이 현재 파일과 다릅니다. 기존 파일을 덮어쓰지 마세요.")
    column_query = (
        "SELECT COLUMN_TYPE, IS_NULLABLE FROM information_schema.COLUMNS "
        "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'learning_diagnosis_rounds' "
        "AND COLUMN_NAME = 'selection_seed';"
    )
    column = sql(column_query).strip()
    if recorded and not column:
        raise RuntimeError("004 이력은 있지만 selection_seed 컬럼이 없습니다. DB 상태를 확인하세요.")
    if not column:
        sql((BACKEND / "db/mysql" / LIVE_MIGRATION).read_text())
        column = sql(column_query).strip()
    parts = column.split("\t")
    if len(parts) != 2 or parts[0].lower() not in ("bigint", "bigint(20)") or parts[1] != "YES":
        raise RuntimeError("selection_seed의 자료형·NULL 허용 설정이 코드와 다릅니다.")
    if not recorded:
        # MySQL DDL commits independently. A prior successful ALTER without its
        # history row is adopted only after the exact column shape is verified.
        sql("INSERT INTO capstone_schema_migrations (version, content_sha256) "
            f"VALUES ('{LIVE_MIGRATION}', '{digest}');")
        print("004 적용 완료: selection_seed 추가, 기존 회차 데이터 유지", flush=True)
    else:
        print("004 적용 상태 확인: 이미 완료되어 재실행하지 않았습니다.", flush=True)
    check_schema((*BASE_MIGRATIONS, LIVE_MIGRATION))
    migrate_auth()


def migrate_auth():
    digest = hashlib.sha256((BACKEND / "db/mysql" / AUTH_MIGRATION).read_bytes()).hexdigest()
    recorded = sql("SELECT content_sha256 FROM capstone_schema_migrations "
                   f"WHERE version='{AUTH_MIGRATION}';").strip()
    if recorded and recorded != digest:
        raise RuntimeError("005 적용 파일 해시가 다릅니다.")
    columns = sql("SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() "
                  "AND TABLE_NAME='users' AND COLUMN_NAME IN ('email_verified_at','nickname','verified_school');").splitlines()
    table = sql("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() "
                "AND TABLE_NAME='email_verifications';").strip() == '1'
    if not columns and not table and not recorded:
        sql((BACKEND / "db/mysql" / AUTH_MIGRATION).read_text())
    elif len(columns) != 3 or not table:
        raise RuntimeError("005가 일부만 적용됐습니다. 기존 DB를 초기화하지 말고 스키마를 확인하세요.")
    expected = {'email_verified_at': ('datetime(6)', 'YES'), 'nickname': ('varchar(20)', 'YES'),
                'verified_school': ('varchar(30)', 'YES')}
    for name, shape in expected.items():
        actual = sql("SELECT COLUMN_TYPE,IS_NULLABLE FROM information_schema.COLUMNS "
                     f"WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='users' AND COLUMN_NAME='{name}';").strip()
        if tuple(actual.split('\t')) != shape:
            raise RuntimeError("005 회원 컬럼 형식이 다릅니다: " + name)
    email_columns = dict((r.split('\t')[0], tuple(r.split('\t')[1:])) for r in sql(
        "SELECT COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE FROM information_schema.COLUMNS "
        "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='email_verifications';").splitlines())
    required = {'id': ('bigint','NO'), 'user_id': ('bigint','NO'), 'code_hash': ('varchar(255)','NO'),
                'issued_at': ('datetime(6)','NO'), 'expires_at': ('datetime(6)','NO'),
                'failed_attempts': ('int','NO'), 'used_at': ('datetime(6)','YES')}
    if email_columns != required:
        raise RuntimeError("인증 테이블 컬럼 형식이 다릅니다.")
    if not recorded:
        sql("INSERT INTO capstone_schema_migrations(version,content_sha256) "
            f"VALUES ('{AUTH_MIGRATION}','{digest}');")
    check_schema()
    print("005 인증 스키마 확인 완료: 기존 회원은 미인증 상태로 유지합니다.", flush=True)


def setup(port, db_port):
    check_resources()
    if CONTAINER_ENV.exists() != BACKEND_ENV.exists():
        raise RuntimeError("DB 설정 파일 일부가 없습니다. 기존 설정부터 확인하세요.")
    if not CONTAINER_ENV.exists():
        CONFIG.mkdir(parents=True, mode=0o700, exist_ok=True)
        password = secrets.token_hex(24)
        private_env(CONTAINER_ENV, {
            "MYSQL_ROOT_PASSWORD": secrets.token_hex(24),
            "MYSQL_DATABASE": "capstone_study_db",
            "MYSQL_USER": "capstone_study_app",
            "MYSQL_PASSWORD": password,
        })
        private_env(BACKEND_ENV, {
            "CAPSTONE_DB_HOST": "127.0.0.1",
            "CAPSTONE_DB_PORT": str(db_port),
            "CAPSTONE_DB_NAME": "capstone_study_db",
            "CAPSTONE_DB_USER": "capstone_study_app",
            "CAPSTONE_DB_PASSWORD": password,
            "SPRING_PROFILES_ACTIVE": "mysql",
            "SPRING_JPA_HIBERNATE_DDL_AUTO": "validate",
            "SERVER_PORT": str(port),
            "SERVER_ADDRESS": "127.0.0.1",
            "AI_GRADING_ENABLED": "false",
        })
    compose("up", "-d", "--wait", "--wait-timeout", "180")
    migrate()
    print("MySQL 준비 완료: 127.0.0.1:" + read_env(BACKEND_ENV)["CAPSTONE_DB_PORT"]
          + " / capstone_study_db", flush=True)
    print("백엔드 설정 파일:", BACKEND_ENV, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("setup", "start", "migrate", "run-backend", "status", "stop", "sql"))
    parser.add_argument("--backend-port", type=int, default=8080,
                        help="최초 setup 시 백엔드 포트. 기존 설정 파일은 유지합니다.")
    parser.add_argument("--db-port", type=int, default=3306,
                        help="최초 setup 시 MySQL 호스트 포트. 기존 설정 파일은 유지합니다.")
    parser.add_argument("--auth-mode", choices=("local", "smtp"),
                        help="run-backend 전용: 로컬 콘솔 인증 또는 실제 SMTP 발송")
    parser.add_argument("--run-port", type=int, help="run-backend 전용 임시 서버 포트")
    args = parser.parse_args()
    if not 1 <= args.backend_port <= 65535 or not 1 <= args.db_port <= 65535:
        parser.error("포트는 1~65535 범위여야 합니다.")
    if args.action in ("setup", "start"):
        setup(args.backend_port, args.db_port)
    elif args.action == "migrate":
        migrate()
    elif args.action == "run-backend":
        check_resources()
        check_schema()
        environment = os.environ.copy()
        environment.update(read_env(BACKEND_ENV))
        # The saved local default is disabled. Explicit AI settings in the current
        # terminal must win so an opted-in grading setup can actually be enabled.
        for key in ("AI_GRADING_ENABLED", "AI_GRADING_APPROVED_DIR",
                    "AI_APPROVAL_HMAC_KEY", "OPENAI_API_KEY", "AI_GRADING_MODEL"):
            if key in os.environ:
                environment[key] = os.environ[key]
        if args.auth_mode:
            profiles = environment.get("SPRING_PROFILES_ACTIVE", "mysql").split(",")
            if args.auth_mode == "local" and "prod" in profiles:
                raise RuntimeError("운영 환경에서는 콘솔 인증을 사용할 수 없습니다.")
            environment["SPRING_PROFILES_ACTIVE"] = ",".join(dict.fromkeys([*profiles, args.auth_mode]))
        if args.run_port:
            if not 1 <= args.run_port <= 65535:
                raise RuntimeError("서버 포트는 1~65535 범위여야 합니다.")
            environment["SERVER_PORT"] = str(args.run_port)
        command = [shutil.which("mvn") or "mvn"]
        if environment.get("CAPSTONE_MAVEN_REPO"):
            command.append("-Dmaven.repo.local=" + environment["CAPSTONE_MAVEN_REPO"])
        command.append("spring-boot:run")
        os.chdir(BACKEND)
        os.execvpe(command[0], command, environment)
    elif args.action == "status":
        compose("ps")
        check_schema()
        print(sql("SELECT VERSION(), DATABASE(), CURRENT_USER(); "
                  "SHOW SESSION STATUS LIKE 'Ssl_cipher';"), end="")
    elif args.action == "sql":
        # Read SQL from stdin; credentials remain inside the container environment.
        print(sql(sys.stdin.read()), end="")
    else:
        check_resources()
        compose("stop", "mysql")
        print("MySQL을 중지했습니다. DB 볼륨과 설정 파일은 유지됩니다.")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, subprocess.CalledProcessError) as error:
        print("로컬 MySQL 작업 실패:", error, file=sys.stderr)
        if isinstance(error, subprocess.CalledProcessError) and error.stderr:
            print(error.stderr, file=sys.stderr)
        sys.exit(1)
