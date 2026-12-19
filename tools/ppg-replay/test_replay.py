# @Author: TwentyfiveBTea
# @Date: 2026/12/19
# @Description: 验证采样日志解析、尾包及回放轮次隔离
import unittest
from unittest.mock import Mock

from replay import load_samples, packets


class ReplayTest(unittest.TestCase):
    def test_rounds(self):
        samples = [[i, i + 1] for i in range(504)]
        first = list(packets(samples, "test", 100))
        second = next(packets(samples, "test", 20260))
        self.assertEqual([len(m["samples"]) for m in first], [25] * 20 + [4])
        self.assertEqual([s for m in first for s in m["samples"]], samples)
        self.assertEqual(first[-1]["timestamp"], 20100)
        self.assertEqual(first[-1]["sequence"], 21)
        self.assertNotEqual(first[0]["sessionId"], second["sessionId"])
        self.assertEqual(second["sequence"], 1)

    def test_log(self):
        path = Mock()
        path.read_text.return_value = "PART_ID 0x15\nRED IR\n1 2\nms 40\n"
        self.assertEqual(load_samples(path), [[1, 2]])
        for invalid in ("", "1", "1 -1", "262144 2", "1 2 3", "ms 0"):
            path.read_text.return_value = "RED IR\n" + invalid
            with self.assertRaises(ValueError):
                load_samples(path)
