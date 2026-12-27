"""↑/↓ 本地命令历史回放（Kali/bash 风格）回归测试。"""

from __future__ import annotations

import os

import pytest

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

from PySide6.QtCore import Qt  # noqa: E402
from PySide6.QtGui import QKeyEvent  # noqa: E402
from PySide6.QtWidgets import QApplication  # noqa: E402

from sshmanager.terminal import ShellHistory, TerminalView  # noqa: E402

_app: QApplication | None = None


def _application() -> QApplication:
    global _app
    if _app is None:
        _app = QApplication.instance() or QApplication([])
    return _app


def _make_history(items=None, enabled=True):
    sent: list[bytes] = []
    recorded: list[str] = []
    data = list(items or [])

    def record(text: str) -> None:
        recorded.append(text)
        data.append(text)  # provider 按时间正序（旧 → 新），与 TerminalTab._history_commands 一致

    history = ShellHistory(
        provider=lambda: list(data),
        send=sent.append,
        record=record,
        enabled=enabled,
    )
    return history, sent, recorded, data


def test_enter_records_and_up_down_cycle():
    h, sent, recorded, _ = _make_history()

    h.feed(b"ls -la\r")
    h.feed(b"cd /tmp\r")
    h.feed(b"echo partial")
    assert recorded == ["ls -la", "cd /tmp"]
    assert h.current_line == "echo partial"

    # 第 1 次 ↑：回到最近一条
    assert h.navigate(True) is True
    assert h.current_line == "cd /tmp"
    assert sent[-1] == b"\x7f" * len("echo partial") + b"cd /tmp"

    # 第 2 次 ↑：更早一条
    assert h.navigate(True) is True
    assert h.current_line == "ls -la"

    # 到头后再 ↑ 不动作、不发给远端
    before = len(sent)
    assert h.navigate(True) is True
    assert h.current_line == "ls -la"
    assert len(sent) == before

    # ↓ 前进
    assert h.navigate(False) is True
    assert h.current_line == "cd /tmp"
    assert h.navigate(False) is True
    assert h.current_line == "echo partial"  # 回到按 ↑ 前的草稿

    # 再 ↓ 保持草稿
    before = len(sent)
    assert h.navigate(False) is True
    assert h.current_line == "echo partial"
    assert len(sent) == before


def test_up_cycles_all_history_regardless_of_draft():
    """Kali/bash 默认 previous-history：整行替换，不按前缀过滤。"""

    h, sent, recorded, _ = _make_history()
    h.feed(b"git status\r")
    h.feed(b"git log\r")
    h.feed(b"ls\r")

    h.feed(b"git ")
    assert h.navigate(True) is True
    assert h.current_line == "ls"
    assert h.navigate(True) is True
    assert h.current_line == "git log"
    assert h.navigate(True) is True
    assert h.current_line == "git status"
    assert h.navigate(True) is True  # 到头保持
    assert h.current_line == "git status"
    assert h.navigate(False) is True
    assert h.current_line == "git log"
    assert h.navigate(False) is True
    assert h.navigate(False) is True
    assert h.current_line == "git "  # 回到草稿


def test_inline_editing_backspace_ctrl_u_ctrl_w_and_cursor():
    h, sent, recorded, _ = _make_history()
    h.feed(b"echo hello world")
    assert h.current_line == "echo hello world"

    h.feed(b"\x7f")
    assert h.current_line == "echo hello worl"

    h.feed(b"\x17")  # Ctrl+W：删掉最后一个词
    assert h.current_line == "echo hello "
    h.feed(b"\x17")  # 再删一次
    assert h.current_line == "echo "

    h.feed(b"abc\x15def\r")  # Ctrl+U 清行后再输入
    assert recorded == ["def"]

    h.feed(b"one two")
    h.feed(b"\x1b[D\x1b[D\x1b[D")  # 左移 3，光标落在 't' 前
    h.feed(b"X")
    assert h.current_line == "one Xtwo"


def test_ss3_cursor_keys_do_not_pollute_line_buffer():
    h, sent, recorded, _ = _make_history(["ls"])
    h.feed(b"echo hi")
    h.feed(b"\x1bOA\x1bOB")  # 应用模式上下键（vim/less 里）
    assert h.current_line == "echo hi"
    assert h.navigate(True) is True
    assert h.current_line == "ls"
    assert sent[-1] == b"\x7f" * len("echo hi") + b"ls"


def test_disabled_or_empty_history_passes_through():
    h, sent, recorded, data = _make_history(enabled=False)
    data.append("ls")
    assert h.navigate(True) is False
    assert not sent

    h.enabled = True
    data.clear()
    assert h.navigate(True) is False

    # 禁用时仍会跟踪输入行，但不拦截按键
    h.feed(b"pwd\r")
    assert recorded == ["pwd"]


def test_view_intercepts_up_down_except_application_cursor_mode():
    _application()
    view = TerminalView(columns=60, rows=8)
    view.resize(600, 200)
    view.show()

    sent: list[bytes] = []
    recorded: list[str] = []
    entries = ["echo first", "echo second"]
    view.line_history = ShellHistory(
        provider=lambda: list(entries),
        send=sent.append,
        record=recorded.append,
    )
    view.data_to_send.connect(sent.append)

    def press(key: int) -> None:
        event = QKeyEvent(QKeyEvent.Type.KeyPress, key, Qt.KeyboardModifier.NoModifier)
        view.keyPressEvent(event)

    # 键入一半命令，然后 ↑/↓ 回放
    view.line_history.feed(b"echo draft")
    press(Qt.Key.Key_Up)
    assert view.line_history.current_line == "echo second"
    assert b"\x1b[A" not in sent[-1]
    press(Qt.Key.Key_Down)
    assert view.line_history.current_line == "echo draft"

    # 全屏程序打开 DECCKM 后，↑/↓ 按应用光标模式（SS3）原样发远端
    view.feed(b"\x1b[?1h")
    assert view.emulator.application_cursor_keys is True
    before = len(sent)
    press(Qt.Key.Key_Up)
    assert len(sent) == before + 1
    assert sent[-1] == b"\x1bOA"

    # 关闭开关后同样原样发远端
    view.feed(b"\x1b[?1l")
    view.history_keys_enabled = False
    before = len(sent)
    press(Qt.Key.Key_Up)
    assert sent[-1] == b"\x1b[A"

    view.close()
