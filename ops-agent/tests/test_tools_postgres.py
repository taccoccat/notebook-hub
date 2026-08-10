"""explain_query의 read-only 가드 테스트 — DB 접속 없이 검증 로직만."""

from __future__ import annotations

import pytest

from ops_agent.tools.postgres import UnsafeQueryError, _validate_select_only


def test_select_allowed():
    assert _validate_select_only("SELECT * FROM notes;") == "SELECT * FROM notes"


def test_lowercase_select_allowed():
    assert _validate_select_only("  select 1  ") == "select 1"


@pytest.mark.parametrize(
    "sql",
    [
        "DELETE FROM notes",
        "UPDATE notes SET title='x'",
        "DROP TABLE notes",
        "INSERT INTO notes VALUES (1)",
        "TRUNCATE notes",
    ],
)
def test_write_statements_rejected(sql):
    with pytest.raises(UnsafeQueryError):
        _validate_select_only(sql)


def test_multi_statement_rejected():
    with pytest.raises(UnsafeQueryError):
        _validate_select_only("SELECT 1; DELETE FROM notes")
