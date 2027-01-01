import http.server
import shutil
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path

SOURCE = (Path(__file__).resolve().parents[1]
          / "tsvsettings/src/org/lineageos/tsvsettings/RateLimit.java")

DRIVER = """
package org.lineageos.tsvsettings;

import java.net.HttpURLConnection;
import java.net.URL;

public class Ask {
    public static void main(String[] args) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(args[0]).openConnection();
        System.out.println(RateLimit.until(c.getResponseCode(), c));
    }
}
"""

# 1 700 000 000 is 20 seconds after a whole minute.
RESET, NEXT_MINUTE = "1700000000", "1700000040000"


class Answer(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        code, remaining, reset = self.server.answer
        self.send_response(code)
        if remaining is not None:
            self.send_header("x-ratelimit-remaining", remaining)
        if reset is not None:
            self.send_header("X-RateLimit-Reset", reset)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, *args):
        pass


@unittest.skipUnless(shutil.which("javac"), "no Java compiler")
class RateLimitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        directory = tempfile.TemporaryDirectory(prefix="tsv-rate-test-")
        cls.addClassCleanup(directory.cleanup)
        cls.classes = directory.name
        driver = Path(directory.name) / "Ask.java"
        driver.write_text(DRIVER)
        subprocess.run(["javac", "-d", cls.classes, str(SOURCE), str(driver)], check=True)
        cls.server = http.server.HTTPServer(("127.0.0.1", 0), Answer)
        cls.addClassCleanup(cls.server.server_close)
        cls.addClassCleanup(cls.server.shutdown)
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    def until(self, code, remaining, reset):
        self.server.answer = code, remaining, reset
        url = "http://127.0.0.1:%d/" % self.server.server_port
        return subprocess.run(
            ["java", "-cp", self.classes, "org.lineageos.tsvsettings.Ask", url],
            check=True, capture_output=True, text=True).stdout.strip()

    def test_used_up(self):
        for code in (403, 429):
            self.assertEqual(self.until(code, "0", RESET), NEXT_MINUTE)

    def test_whole_minute_stays(self):
        self.assertEqual(self.until(403, "0", "1699999980"), "1699999980000")

    def test_other_answers_keep_their_text(self):
        for answer in ((403, None, None), (403, "12", RESET), (429, None, RESET),
                       (200, "0", RESET), (404, "0", RESET), (503, "0", RESET),
                       (403, "0", None), (403, "0", "soon"), (403, "0", "-5"),
                       (403, "0", "9999999999999999")):
            with self.subTest(answer=answer):
                self.assertEqual(self.until(*answer), "0")


if __name__ == "__main__":
    unittest.main()
