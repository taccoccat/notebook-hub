"""Context Manager — 대화 메시지와 토큰 사용량을 관리한다.

Messages API는 stateless라 매 호출마다 전체 대화를 다시 보낸다. 대화가 길어지면
비용·한도 문제가 생기므로 예산 초과 시 오래된 메시지를 잘라낸다(trim).

주의: 토큰 추정은 대략치(문자수/4)다. 정밀한 값이 필요하면 count_tokens API를 쓰면
되지만, trim 판단용으로는 호출 비용 없는 추정치로 충분하다. 실제 소비량은
record_usage()로 API 응답의 usage를 누적해 정확히 추적한다.
"""

from __future__ import annotations

import json
from typing import Any

Message = dict[str, Any]


class ContextManager:
    def __init__(self, *, max_estimated_tokens: int = 50_000, keep_recent: int = 10) -> None:
        self._messages: list[Message] = []
        self._max_estimated_tokens = max_estimated_tokens
        self._keep_recent = keep_recent
        self.total_input_tokens = 0
        self.total_output_tokens = 0

    @property
    def messages(self) -> list[Message]:
        return self._messages

    def add_user(self, content: Any) -> None:
        self._messages.append({"role": "user", "content": content})
        self._trim_if_needed()

    def add_assistant(self, content: Any) -> None:
        self._messages.append({"role": "assistant", "content": content})
        self._trim_if_needed()

    def record_usage(self, input_tokens: int, output_tokens: int) -> None:
        """API 응답의 usage를 누적 — CostTracker(W6)가 이 값으로 비용을 계산한다."""
        self.total_input_tokens += input_tokens
        self.total_output_tokens += output_tokens

    def estimated_tokens(self) -> int:
        # 영문 기준 1토큰 ≈ 4자. 한글은 더 많이 나오지만 trim 트리거 목적이라 보수적이면 충분.
        total_chars = sum(len(json.dumps(m, ensure_ascii=False)) for m in self._messages)
        return total_chars // 4

    def _trim_if_needed(self) -> None:
        """예산 초과 시 앞쪽 메시지를 2개(assistant+user) 단위로 제거한다.

        - messages[0](최초 alert 컨텍스트)은 항상 유지 — Agent가 목적을 잃지 않게.
        - 2개 단위로 지우는 이유: 루프는 assistant(tool_use) → user(tool_result) 쌍으로
          쌓이는데, 쌍이 깨지면 API가 tool_use/tool_result 불일치로 400을 던진다.
        """
        while (
            self.estimated_tokens() > self._max_estimated_tokens
            and len(self._messages) > 1 + self._keep_recent
        ):
            del self._messages[1:3]
