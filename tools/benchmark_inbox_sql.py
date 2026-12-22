"""Run after :app:compileDebugKotlin. Use the generated Room queries and schema."""
import json
import re
import sqlite3
import statistics
import time
from pathlib import Path

APP = Path(__file__).resolve().parents[1] / "app"
DAO = APP / "build/generated/ksp/debug/kotlin/com/hiosdra/hreader/adapter/persistence/room/dao"


def query(dao, method):
    source = (DAO / f"{dao}_Impl.kt").read_text()
    function = source.split(f"fun {method}(", 1)[1]
    sql = function.split("val _sql: String = ", 1)[1]
    if sql.startswith('"""'):
        return re.sub(r"^\s*\|", "", sql.split('"""')[1], flags=re.MULTILINE)
    return json.loads(sql.splitlines()[0])


def fixture():
    db = sqlite3.connect(":memory:")
    schema = max((APP / "schemas").glob("*/*.json"), key=lambda file: int(file.stem))
    for table in json.loads(schema.read_text())["database"]["entities"]:
        name = table["tableName"]
        if name in {"articles", "feeds", "article_story_links", "article_embeddings"}:
            for definition in [table, *table.get("indices", [])]:
                db.execute(definition["createSql"].replace("${TABLE_NAME}", name))
    for feed in range(1, 6):
        db.execute("INSERT INTO feeds VALUES (?, 'Feed', NULL, ?, 0, 1, 0)", (feed, f"https://example.org/{feed}"))
    for i in range(1100):
        feed = 1 if i < 381 else 2 + i % 4
        db.execute(
            "INSERT INTO articles(id,title,url,publishedAt,content,preview,feedId,enclosures,status,pendingSync) "
            "VALUES (?, ?, ?, ?, ?, ?, ?, '[]', 'UNREAD', 0)",
            (str(i), f"Story {i}", f"https://example.org/item/{i}", i, "x" * 4096, "p" * 400, feed),
        )
        if i % 5:
            db.execute("INSERT INTO article_story_links VALUES (?, ?, 1.0)", (i, i // 2))
            db.execute("INSERT INTO article_embeddings VALUES (?, zeroblob(1024), 'model', 0)", (i,))
    db.commit()
    return db


def median_ms(operation):
    times = []
    for i in range(12):
        start = time.perf_counter_ns()
        operation()
        if i >= 3:
            times.append((time.perf_counter_ns() - start) / 1e6)
    return statistics.median(times)


def compare_join(db, dao, method, params, alias):
    current = query(dao, method)
    old = current.replace(f"{alias}.entryId = CAST(a.id AS INTEGER)", f"a.id = CAST({alias}.entryId AS TEXT)")
    if current == old or db.execute(old, params).fetchall() != db.execute(current, params).fetchall():
        raise AssertionError(method)
    before, after = [median_ms(lambda: db.execute(sql, params).fetchall()) for sql in (old, current)]
    print(f"{method} before_ms={before:.3f} after_ms={after:.3f} speedup={before / after:.1f}x")


def reader(db):
    methods = ["countList", "getPublishedAt", "countVisibleArticle", "countArticlesBefore",
               "getListWindowBefore", "getListWindowAfter"]
    queries = [query("ArticleQueryDao", name) for name in methods]
    filters = (1, 1, 0, "READ", 2000)
    anchor = filters + (21, 21, "21")
    values = [filters, ("21",), filters + ("21",), anchor, anchor + (50,), anchor + (50,)]

    def read_window():
        return [db.execute(sql, params).fetchall() for sql, params in zip(queries, values)]

    result = read_window()
    if result[:4] != [[(381,)], [(21,)], [(1,)], [(21,)]] or list(map(len, result[4:])) != [21, 50]:
        raise AssertionError(result)
    print(f"reader_window_22_of_381 median_ms={median_ms(read_window):.3f}")


if __name__ == "__main__":
    connection = fixture()
    reader(connection)
    compare_join(connection, "ArticleStoryDao", "getArticlesMissingEmbedding", ("model", 0, 150), "e")
    compare_join(connection, "ArticleHistorySourceDao", "briefCandidates", ("model", 0, "READ", None, None, None, None, None, None, 500), "l")
