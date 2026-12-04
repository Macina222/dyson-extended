"""Checks for the collector's riskiest logic. Run:  python -m unittest discover collector"""
import tempfile
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

import api
import notify

HEADER = "timestamp_utc,temp_c,humidity_pct,pm25,pm10,pm25_raw,pm10_raw,voc,nox,hcho,hcho_raw,fpwr\n"


def row(minute: int, pm: int = 5) -> str:
    return f"2026-12-01T10:{minute:02d}:00Z,21.0,45,{pm},{pm},{pm},{pm},10,10,1,20,ON\n"


class CsvTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.csv = Path(self.dir.name) / "env.csv"
        patcher = mock.patch.object(api, "CANDIDATES", [self.csv])
        patcher.start()
        self.addCleanup(patcher.stop)
        self.addCleanup(self.dir.cleanup)

    def write(self, text: str):
        self.csv.write_text(HEADER + text)

    def page_all(self, limit: int) -> list[int]:
        seen, since = [], 0
        while True:
            p = api.build_rows_payload(since, limit)
            seen += [r[0] for r in p["rows"]]
            since = p["next_since"]
            if not p["more"]:
                return seen

    def test_paging_returns_every_reading_once(self):
        # minute 3 logged twice (two loggers), with a half-written line in the middle
        self.write("".join(row(m) for m in range(3)) + row(3, pm=1) + row(3, pm=9)
                   + "2026-12-0" + "".join(row(m) for m in range(4, 12)))
        for limit in (1, 5, 50):
            seen = self.page_all(limit)
            self.assertEqual(seen, sorted(set(seen)), f"limit={limit}")
            # minute 4 shares its line with the broken one, so it is lost; all others arrive
            self.assertEqual(len(seen), 11, f"limit={limit}")
        pm = {r[0]: r[1] for r in api.build_rows_payload(0, 50)["rows"]}
        t3 = int(datetime.fromisoformat("2026-12-01T10:03:00+00:00").timestamp())
        self.assertEqual(pm[t3], 9.0)  # the last value wins, like the dashboard

    def test_rows_after_since_in_a_big_file(self):
        # big enough for the binary search in build_rows_payload; a broken line sits mid-file
        start = datetime(2026, 12, 1, tzinfo=timezone.utc)
        lines = [(start + timedelta(minutes=m)).strftime("%Y-%m-%dT%H:%M:%SZ") + ",21.0,45,5,5,5,5,10,10,1,20,ON\n"
                 for m in range(3000)]
        lines[1500] = "2026-12-0\n"
        self.write("".join(lines))
        t0 = int(start.timestamp())
        for m in (-1, 0, 1, 777, 1499, 1500, 2998, 2999, 5000):
            got = [r[0] for r in api.build_rows_payload(t0 + m * 60, 10000)["rows"]]
            want = [t0 + k * 60 for k in range(max(m + 1, 0), 3000) if k != 1500]
            self.assertEqual(got, want, f"since minute {m}")

    def test_load_rows_tail_matches_full_read(self):
        self.write("".join(row(m) for m in range(60)))
        full = api.load_rows(max_rows=1000)
        for n in (1, 7, 59, 60):
            self.assertEqual(api.load_rows(max_rows=n), full[-n:], f"max_rows={n}")

    def test_broken_line_does_not_fail_readers(self):
        self.write(row(0) + "2026-12-0")
        self.assertEqual(len(api.load_rows()), 1)


class NotifyTest(unittest.TestCase):
    def test_quiet_hours_cross_midnight(self):
        cfg = {"quiet_hours": [23, 7]}
        at = lambda h: datetime(2026, 12, 1, h).astimezone()  # noqa: E731
        self.assertEqual([notify.in_quiet_hours(cfg, at(h)) for h in (22, 23, 0, 6, 7)],
                         [False, True, True, True, False])
        self.assertFalse(notify.in_quiet_hours({"quiet_hours": [0, 0]}, at(3)))

    def test_water_tank_rule(self):
        def fires(codes):
            return notify.rule_water_tank([{"wacd": c} for c in codes], None, {})["firing"]
        out = ["NONE"] * 20
        self.assertFalse(fires(out[:-1] + ["TNKE"]))                         # one row could be a blip
        self.assertTrue(fires(out[:-notify.TANK_EMPTY_MIN] + ["TNKE"] * notify.TANK_EMPTY_MIN))
        self.assertFalse(fires(out[:-14] + ["TNKP"] * 14))                   # out for a refill: quiet
        self.assertTrue(fires(["TNKP"] * notify.TANK_REMOVED_MIN))           # forgotten out
        self.assertIsNone(notify.rule_water_tank([{"wacd": "NONE"}, {"wacd": ""}], None, {}))  # not logged

    def test_failed_send_keeps_the_others_saved(self):
        firing = {"firing": True, "clear": False, "title": "t", "message": "m", "priority": 3, "tags": []}
        cfg = {"enabled": {"a": True, "b": True}, "quiet_hours": [0, 0]}
        sent = []

        def fake_send(cfg, title, *a):
            if len(sent) == 1:
                raise OSError("ntfy down")
            sent.append(title)

        with tempfile.TemporaryDirectory() as d, \
                mock.patch.object(notify, "STATE_FILE", Path(d) / "state.json"), \
                mock.patch.object(notify, "evaluate", return_value=[("a", firing), ("b", firing)]), \
                mock.patch.object(notify, "send", side_effect=fake_send):
            notify.run_once(cfg)
            state = notify.load_json(notify.STATE_FILE, {})
        self.assertTrue(state["a"]["open"])   # sent and saved: not sent again next round
        self.assertNotIn("b", state)          # failed: retried next round


if __name__ == "__main__":
    unittest.main()
