"""explain_query — PostgreSQL EXPLAIN ANALYZE.

EXPLAIN ANALYZE는 쿼리를 '실제로 실행'하므로 위험하다. read-only를 강제하는 두 겹 방어:
1. SELECT 단일 문장만 허용 (문자열 검사)
2. 트랜잭션 안에서 실행 후 무조건 rollback (혹시 뚫려도 커밋되지 않음)
"""

from __future__ import annotations

import psycopg

from ops_agent.harness.executor import TransientToolError

MAX_PLAN_LINES = 60


class UnsafeQueryError(Exception):
    """SELECT 이외의 쿼리 또는 다중 문장 시도."""


def _validate_select_only(sql: str) -> str:
    stripped = sql.strip().rstrip(";").strip()
    if not stripped.lower().startswith("select"):
        raise UnsafeQueryError("SELECT 문만 허용됩니다.")
    if ";" in stripped:
        raise UnsafeQueryError("다중 문장은 허용되지 않습니다.")
    return stripped


def explain_query(dsn: str, sql: str) -> str:
    stripped = _validate_select_only(sql)
    try:
        with psycopg.connect(dsn, connect_timeout=5) as conn:
            try:
                cur = conn.execute(f"EXPLAIN (ANALYZE, BUFFERS) {stripped}")  # type: ignore[arg-type]
                rows = cur.fetchall()
            finally:
                conn.rollback()  # ANALYZE가 실행한 내용을 무조건 되돌린다
    except psycopg.OperationalError as e:
        raise TransientToolError(f"PostgreSQL 접속 실패: {e}") from e
    except psycopg.Error as e:
        return f"EXPLAIN 실패: {e}"

    plan_lines = [str(row[0]) for row in rows][:MAX_PLAN_LINES]
    return "\n".join(["실행 계획 (EXPLAIN ANALYZE, rollback됨):", *plan_lines])
