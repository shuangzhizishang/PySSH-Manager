"""终端当前命令行跟踪与本地命令历史回放（Kali / bash 风格 ↑/↓）。

远端 shell 未必开启 readline 历史（受限 shell、面板 shell、每次重连历史清空等），
所以这里在客户端维护一条「当前输入行」和一份按主机持久化的命令历史：

- 用户键入的字符、退格、Ctrl+U/W/K、方向键等都会更新当前输入行；
- 按 Enter 时把整行交给回调记进 :class:`~sshmanager.commands.CommandStore`；
- 按 ↑ 把当前行替换成上一条历史命令（与 Kali/bash 默认 ``previous-history``
  一致，整行替换、不按前缀过滤），按 ↓ 往前走，回到按 ↑ 之前的内容；
- 没有历史记录时把按键交还远端。

替换当前行用退格（``\\x7f``）逐字删除，而不是 CSI 清行：readline 和受限 shell
都能正确处理退格，不会把转义序列当成普通字符插进命令行。
"""

from __future__ import annotations

from typing import Callable

CSI_LEFT = "\x1b[D"
CSI_RIGHT = "\x1b[C"
CSI_HOME = "\x1b[H"
CSI_END = "\x1b[F"
CSI_DELETE = "\x1b[3~"


class ShellHistory:
    """跟踪一行终端输入，并实现 ↑/↓ 历史回放。"""

    def __init__(
        self,
        provider: Callable[[], list[str]],
        send: Callable[[bytes], None],
        record: Callable[[str], None],
        enabled: bool = True,
    ) -> None:
        self.provider = provider
        self.send = send
        self.record = record
        self.enabled = enabled
        self.reset()

    def reset(self) -> None:
        """清空当前输入行与导航状态（连接重建、外部发命令时调用）。"""
        self._buf: list[str] = []
        self._cursor = 0
        self._items: list[str] = []
        self._index = -1
        self._draft = ""
        self._navigating = False

    @property
    def current_line(self) -> str:
        return "".join(self._buf)

    @property
    def navigating(self) -> bool:
        return self._navigating

    def _leave_navigation(self) -> None:
        self._navigating = False
        self._items = []
        self._index = -1
        self._draft = ""

    # ------------------------------------------------------------------
    # 输入跟踪
    # ------------------------------------------------------------------

    def feed(self, data: bytes) -> None:
        """录入用户发给终端的字节，维护当前行；回车时提交历史。"""

        if not data:
            return

        # 导航途中一旦有新的编辑输入，就退出回放状态
        if self._navigating:
            self._leave_navigation()

        text = data.decode("utf-8", errors="ignore")
        i = 0
        length = len(text)

        while i < length:
            ch = text[i]

            # SS3 序列（应用光标模式）：\x1bO + 一个最终字节
            if ch == "\x1b" and i + 2 < length and text[i + 1] == "O":
                final = text[i + 2]
                i += 3
                if final == "D":
                    self._cursor = max(0, self._cursor - 1)
                elif final == "C":
                    self._cursor = min(len(self._buf), self._cursor + 1)
                elif final == "H":
                    self._cursor = 0
                elif final == "F":
                    self._cursor = len(self._buf)
                elif final in ("A", "B"):
                    self._leave_navigation()
                continue

            # CSI 序列：\x1b[ ... 最终字节(@ ~)
            if ch == "\x1b" and i + 1 < length and text[i + 1] == "[":
                end = i + 2
                while end < length and not ("@" <= text[end] <= "~"):
                    end += 1
                seq = text[i : end + 1] if end < length else text[i:]
                i = end + 1 if end < length else length

                if seq == CSI_LEFT:
                    self._cursor = max(0, self._cursor - 1)
                elif seq == CSI_RIGHT:
                    self._cursor = min(len(self._buf), self._cursor + 1)
                elif seq in (CSI_HOME, "\x1b[1~"):
                    self._cursor = 0
                elif seq in (CSI_END, "\x1b[4~"):
                    self._cursor = len(self._buf)
                elif seq == CSI_DELETE:
                    if self._cursor < len(self._buf):
                        del self._buf[self._cursor]
                elif seq in ("\x1b[A", "\x1b[B"):
                    # 未被本地拦截的上下键（如应用光标模式）：交还远端后放弃本地导航
                    self._leave_navigation()
                continue

            i += 1

            if ch == "\x1b":
                self._leave_navigation()
                continue

            if ch in ("\r", "\n"):
                command = self.current_line.strip()
                self.reset()
                if command:
                    self.record(command)
                continue

            if ch in ("\x7f", "\x08"):  # Backspace / DEL
                if self._cursor > 0:
                    del self._buf[self._cursor - 1]
                    self._cursor -= 1
                continue

            if ch == "\x15":  # Ctrl+U：删到行首
                del self._buf[: self._cursor]
                self._cursor = 0
                continue

            if ch == "\x17":  # Ctrl+W：删前一个词
                end = self._cursor
                while end > 0 and self._buf[end - 1].isspace():
                    end -= 1
                while end > 0 and not self._buf[end - 1].isspace():
                    end -= 1
                del self._buf[end : self._cursor]
                self._cursor = end
                continue

            if ch == "\x0b":  # Ctrl+K：删到行尾
                del self._buf[self._cursor :]
                continue

            if ch == "\x03":  # Ctrl+C：放弃整行
                self.reset()
                continue

            if ord(ch) < 0x20 and ch != "\t":
                continue

            self._buf.insert(self._cursor, ch)
            self._cursor += 1

    # ------------------------------------------------------------------
    # ↑/↓ 历史回放
    # ------------------------------------------------------------------

    def navigate(self, up: bool) -> bool:
        """处理上/下键，返回 True 表示已消费（不要再发给远端）。"""

        if not self.enabled or self.provider is None:
            return False

        try:
            items = [str(item).strip() for item in (self.provider() or [])]
        except Exception:
            return False

        items = [item for item in items if item]
        if not items:
            return False

        current = self.current_line

        if not self._navigating:
            self._items = items
            self._draft = current
            self._index = len(items) if up else len(items) - 1
            self._navigating = True

            if not up:
                # 还没按过 ↑ 时直接按 ↓：吞掉按键，保持当前输入不变
                return True

        if up:
            if self._index <= 0:
                return True
            self._index -= 1
        else:
            if self._index >= len(self._items):
                return True
            self._index += 1

        target = self._draft if self._index >= len(self._items) else self._items[self._index]
        self._replace_line(target)

        return True

    def _replace_line(self, target: str) -> None:
        """把当前行替换为 ``target``，只发送可编辑字符，不执行命令。"""

        parts: list[str] = []

        if self._cursor < len(self._buf):
            parts.append(CSI_END)

        parts.append("\x7f" * len(self._buf))
        parts.append(target)

        self._buf = list(target)
        self._cursor = len(self._buf)
        self.send("".join(parts).encode("utf-8"))
