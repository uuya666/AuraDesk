#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
把 MySQL 里的知识库文章搬到 PostgreSQL（cs_agent_kb）。

一次性迁移脚本，可重复执行：按 id upsert，不会产生重复行。
用法（项目根目录）：

    py tools/migrate-knowledge-to-pg.py
    MYSQL_PASSWORD=xxx PG_PASSWORD=yyy py tools/migrate-knowledge-to-pg.py
"""
import os
import sys

import pymysql
import psycopg2

MYSQL = dict(
    host=os.getenv("MYSQL_HOST", "127.0.0.1"),
    port=int(os.getenv("MYSQL_PORT", "3306")),
    user=os.getenv("MYSQL_USER", "root"),
    password=os.getenv("MYSQL_PASSWORD", "123456"),
    database=os.getenv("MYSQL_DB", "cs_agent"),
    charset="utf8mb4",
)

PG = dict(
    host=os.getenv("PG_HOST", "127.0.0.1"),
    port=int(os.getenv("PG_PORT", "5432")),
    user=os.getenv("PG_USER", "postgres"),
    password=os.getenv("PG_PASSWORD", "123456"),
    dbname=os.getenv("PG_DB", "cs_agent_kb"),
)

COLUMNS = ["id", "title", "category", "content", "keywords", "enabled", "created_at", "updated_at"]


def main():
    try:
        mine = pymysql.connect(**MYSQL)
    except Exception as e:
        print("[FAIL] 连不上 MySQL: %s" % e)
        return 1

    with mine:
        with mine.cursor(pymysql.cursors.DictCursor) as cur:
            cur.execute("SELECT %s FROM knowledge_article ORDER BY id" % ", ".join("`%s`" % c for c in COLUMNS))
            rows = cur.fetchall()

    print("MySQL knowledge_article: %d 行" % len(rows))
    if not rows:
        print("没有可迁移的数据，退出")
        return 0

    try:
        pg = psycopg2.connect(**PG)
    except Exception as e:
        print("[FAIL] 连不上 PostgreSQL: %s" % e)
        return 1

    sql = """
        INSERT INTO knowledge_article (id, title, category, content, keywords, enabled, created_at, updated_at)
        VALUES (%(id)s, %(title)s, %(category)s, %(content)s, %(keywords)s, %(enabled)s, %(created_at)s, %(updated_at)s)
        ON CONFLICT (id) DO UPDATE SET
            title = EXCLUDED.title,
            category = EXCLUDED.category,
            content = EXCLUDED.content,
            keywords = EXCLUDED.keywords,
            enabled = EXCLUDED.enabled,
            updated_at = EXCLUDED.updated_at
    """

    with pg:
        with pg.cursor() as cur:
            cur.executemany(sql, rows)
            # BIGSERIAL 不会因为手工插入 id 而前进，必须手动对齐，否则下次新增会撞主键
            cur.execute("SELECT setval(pg_get_serial_sequence('knowledge_article', 'id'), "
                        "COALESCE((SELECT MAX(id) FROM knowledge_article), 1))")
            cur.execute("SELECT count(*) FROM knowledge_article")
            total = cur.fetchone()[0]
    pg.close()

    print("PostgreSQL knowledge_article: %d 行（已迁移 %d 行）" % (total, len(rows)))
    for r in rows:
        print("  #%-4s %-30s %s" % (r["id"], r["title"], r["category"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
