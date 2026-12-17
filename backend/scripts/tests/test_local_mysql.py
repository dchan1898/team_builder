import importlib.util
import os
from pathlib import Path
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location(
    "local_mysql", Path(__file__).resolve().parents[1] / "local_mysql.py")
local_mysql = importlib.util.module_from_spec(spec)
spec.loader.exec_module(local_mysql)


class BackendLaunchEnvironmentTest(unittest.TestCase):
    def launch(self, shell):
        saved = {"AI_GRADING_ENABLED": "false", "SPRING_PROFILES_ACTIVE": "mysql",
                 "CAPSTONE_DB_PORT": "3307"}
        with patch.dict(os.environ, shell, clear=True), \
                patch.object(local_mysql.sys, "argv", ["local_mysql.py", "run-backend", "--auth-mode", "smtp", "--run-port", "18081"]), \
                patch.object(local_mysql, "check_resources"), \
                patch.object(local_mysql, "check_schema"), \
                patch.object(local_mysql, "read_env", return_value=saved), \
                patch.object(local_mysql.shutil, "which", return_value="mvn"), \
                patch.object(local_mysql.os, "chdir"), \
                patch.object(local_mysql.os, "execvpe") as execute:
            local_mysql.main()
            return execute.call_args.args[2]

    def test_grading_remains_disabled_until_explicitly_enabled(self):
        self.assertEqual("false", self.launch({})["AI_GRADING_ENABLED"])

    def test_explicit_ai_settings_reach_the_backend_without_overriding_db(self):
        shell = {"AI_GRADING_ENABLED": "true", "AI_GRADING_APPROVED_DIR": "/test/approved",
                 "AI_APPROVAL_HMAC_KEY": "test-only-hmac", "OPENAI_API_KEY": "test-only-key",
                 "AI_GRADING_MODEL": "test-model", "CAPSTONE_DB_PORT": "9999"}
        result = self.launch(shell)
        for key in shell:
            if key != "CAPSTONE_DB_PORT":
                self.assertEqual(shell[key], result[key])
        self.assertEqual("3307", result["CAPSTONE_DB_PORT"])
        self.assertEqual("mysql,smtp", result["SPRING_PROFILES_ACTIVE"])
        self.assertEqual("18081", result["SERVER_PORT"])


if __name__ == "__main__":
    unittest.main()
