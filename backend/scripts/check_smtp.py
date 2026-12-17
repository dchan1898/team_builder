#!/usr/bin/env python3
"""Check exported Gmail SMTP settings without sending mail or revealing secrets."""

import argparse
import os
import re
import smtplib
import ssl
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--authenticate", action="store_true",
                        help="Test SMTP login over TLS; never send mail")
    args = parser.parse_args()
    username = os.environ.get("MAIL_USERNAME", "")
    password = os.environ.get("MAIL_PASSWORD", "")
    problems = []
    if not username:
        problems.append("MAIL_USERNAME이 현재 터미널에 export되지 않았습니다.")
    elif not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", username):
        problems.append("MAIL_USERNAME의 이메일 형식을 확인해주세요.")
    elif re.search(r"[가-힣]|your[_-]?(?:email|account)|example\.", username, re.I):
        problems.append("MAIL_USERNAME에 예시 문구가 있습니다. 실제 발송용 Google 계정으로 바꿔주세요.")
    if not password:
        problems.append("MAIL_PASSWORD가 현재 터미널에 export되지 않았습니다.")
    else:
        if len(password) != 16:
            problems.append("MAIL_PASSWORD가 16글자가 아닙니다. Gmail 앱 비밀번호인지 확인해주세요.")
        if any(char.isspace() for char in password):
            problems.append("MAIL_PASSWORD에 공백이나 줄바꿈이 남아 있습니다.")
    if problems:
        for problem in problems:
            print("설정 오류: " + problem)
        print("주소와 비밀번호 값은 출력하지 않았습니다.")
        return 1
    print("환경변수 확인: 이메일 형식 정상 / 앱 비밀번호 16글자 / 공백 없음")
    print("주의: 위 검사는 계정과 앱 비밀번호의 일치 여부까지 확인하지 않습니다.")
    if not args.authenticate:
        print("실제 로그인 검사는 --authenticate 옵션으로 실행합니다. 메일은 발송하지 않습니다.")
        return 0
    try:
        with smtplib.SMTP("smtp.gmail.com", 587, timeout=10) as smtp:
            smtp.ehlo()
            smtp.starttls(context=ssl.create_default_context())
            smtp.ehlo()
            smtp.login(username, password)
    except smtplib.SMTPAuthenticationError as error:
        # Print only numeric status codes; never print raw responses or AUTH traffic.
        response = error.smtp_error.decode("utf-8", errors="replace") if isinstance(error.smtp_error, bytes) else str(error.smtp_error)
        enhanced = re.search(r"\b[245]\.\d{1,3}\.\d{1,3}\b", response)
        print("SMTP 인증 실패: {}{}".format(error.smtp_code,
              " / " + enhanced.group() if enhanced else ""))
        if "application-specific password" in response.lower():
            print("Google 응답 분류: 앱 비밀번호 사용이 필요합니다.")
        elif error.smtp_code == 535:
            print("Google 응답 분류: 입력한 계정과 앱 비밀번호 조합이 거부되었습니다.")
            print("앱 비밀번호를 발급한 Google 계정과 MAIL_USERNAME이 같은지 확인해주세요.")
        elif error.smtp_code == 534:
            print("Google 응답 분류: 계정 보안 설정 또는 앱 비밀번호 정책을 확인해야 합니다.")
        else:
            print("Google 응답 분류: SMTP 로그인 거부. 위 숫자 코드를 확인해주세요.")
        return 2
    except (OSError, smtplib.SMTPException) as error:
        print("SMTP 연결 실패: " + type(error).__name__)
        return 3
    print("SMTP 인증 성공: Google에서 계정 인증을 수락했습니다. 메일은 발송하지 않았습니다.")
    print("같은 터미널에서 백엔드를 다시 실행해주세요.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        print("\n점검을 종료했습니다.")
        sys.exit(130)
