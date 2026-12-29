import secrets
from datetime import datetime
from http import HTTPStatus
from urllib.parse import parse_qs


API_ROOT = "/api/greader.php"
USERNAME = "demo"
READ_STATE = "user/-/state/com.google/read"
READING_LIST = "/reader/api/0/stream/contents/user/-/state/com.google/reading-list"
MAX_BODY_BYTES = 1024 * 1024


class GoogleReaderApi:
    def __init__(self, server, lock, artwork_names):
        self.server = server
        self.lock = lock
        self.artwork_names = artwork_names
        self.auth_token = secrets.token_hex(16)
        self.write_token = secrets.token_hex(16)

    def handles(self, path):
        return path.startswith(API_ROOT + "/") or path == "/f.php"

    def get(self, handler, path, query):
        if path == "/f.php":
            return self.send_icon(handler, query)
        if not self.authorized(handler):
            return handler.send_text(HTTPStatus.UNAUTHORIZED, "Unauthorized!", "text/plain")
        endpoint = path.removeprefix(API_ROOT)
        parameters = parse_qs(query)
        if endpoint == "/reader/api/0/token":
            return handler.send_text(HTTPStatus.OK, self.write_token + "\n", "text/plain")
        if endpoint == "/reader/api/0/subscription/list":
            return handler.send_json(HTTPStatus.OK, {"subscriptions": self.subscriptions()})
        if endpoint == "/reader/api/0/unread-count":
            return handler.send_json(HTTPStatus.OK, self.unread_counts())
        if endpoint == READING_LIST:
            return handler.send_json(HTTPStatus.OK, self.reading_list(parameters))
        return handler.send_text(HTTPStatus.NOT_FOUND, "Not found", "text/plain")

    def post(self, handler, path):
        form = self.read_form(handler)
        if form is None:
            return handler.send_text(HTTPStatus.BAD_REQUEST, "Bad request", "text/plain")
        endpoint = path.removeprefix(API_ROOT)
        if endpoint == "/accounts/ClientLogin":
            return self.log_in(handler, form)
        if not self.authorized(handler) or first(form, "T") != self.write_token:
            return handler.send_text(HTTPStatus.UNAUTHORIZED, "Unauthorized!", "text/plain")
        if endpoint == "/reader/api/0/edit-tag":
            return self.edit_tag(handler, form)
        return handler.send_text(HTTPStatus.NOT_FOUND, "Not found", "text/plain")

    def log_in(self, handler, form):
        if first(form, "Email") != USERNAME or first(form, "Passwd") != self.server.token:
            return handler.send_text(HTTPStatus.UNAUTHORIZED, "Unauthorized!", "text/plain")
        session = f"SID={self.auth_token}\nLSID=null\nAuth={self.auth_token}\n"
        return handler.send_text(HTTPStatus.OK, session, "text/plain")

    def edit_tag(self, handler, form):
        added = first(form, "a")
        removed = first(form, "r")
        if READ_STATE not in (added, removed):
            return handler.send_text(HTTPStatus.BAD_REQUEST, "Unsupported tag", "text/plain")
        try:
            entry_ids = [int(value) for value in form.get("i", [])]
        except ValueError:
            return handler.send_text(HTTPStatus.BAD_REQUEST, "Invalid item", "text/plain")
        with self.lock:
            for entry_id in entry_ids:
                entry = self.server.entries.get(entry_id)
                if entry is not None:
                    entry["status"] = "read" if added == READ_STATE else "unread"
        return handler.send_text(HTTPStatus.OK, "OK", "text/plain")

    def authorized(self, handler):
        return handler.headers.get("Authorization", "") == f"GoogleLogin auth={self.auth_token}"

    def read_form(self, handler):
        try:
            length = int(handler.headers.get("Content-Length", "0"))
        except ValueError:
            return None
        if length < 0 or length > MAX_BODY_BYTES:
            return None
        return parse_qs(handler.rfile.read(length).decode("utf-8", "replace"))

    def subscriptions(self):
        with self.lock:
            return [
                {
                    "id": f"feed/{feed['id']}",
                    "title": feed["title"],
                    "categories": [],
                    "url": feed["feed_url"],
                    "htmlUrl": feed["site_url"],
                    "iconUrl": f"{self.server.base_url}/f.php?{feed['id']}",
                }
                for feed in self.server.feeds.values()
            ]

    def unread_counts(self):
        with self.lock:
            counts = [
                {
                    "id": f"feed/{feed_id}",
                    "count": sum(
                        entry["feed_id"] == feed_id and entry["status"] == "unread"
                        for entry in self.server.entries.values()
                    ),
                }
                for feed_id in self.server.feeds
            ]
        return {"max": sum(item["count"] for item in counts), "unreadcounts": counts}

    def reading_list(self, parameters):
        count = max(1, min(1000, int(first(parameters, "n") or 20)))
        offset = int(first(parameters, "c") or 0)
        started_at = int(first(parameters, "ot") or 0)
        with self.lock:
            entries = [
                entry
                for entry in self.server.entries.values()
                if entry["feed_id"] in self.server.feeds
                and (first(parameters, "xt") != READ_STATE or entry["status"] == "unread")
                and published_seconds(entry) >= started_at
            ]
            entries.sort(key=lambda entry: entry["id"], reverse=first(parameters, "r") != "o")
            page = [self.item(entry) for entry in entries[offset : offset + count]]
        response = {"id": "user/-/state/com.google/reading-list", "items": page}
        if offset + count < len(entries):
            response["continuation"] = str(offset + count)
        return response

    def item(self, entry):
        feed = self.server.feeds[entry["feed_id"]]
        categories = ["user/-/state/com.google/reading-list"]
        if entry["status"] == "read":
            categories.append(READ_STATE)
        return {
            "id": f"tag:google.com,2005:reader/item/{entry['id']:016x}",
            "frss:id": str(entry["id"]),
            "title": entry["title"],
            "author": entry["author"],
            "published": published_seconds(entry),
            "canonical": [{"href": entry["url"]}],
            "alternate": [{"href": entry["url"]}],
            "summary": {"content": entry["excerpt_html"]},
            "categories": categories,
            "origin": {
                "streamId": f"feed/{feed['id']}",
                "title": feed["title"],
                "htmlUrl": feed["site_url"],
            },
        }

    def send_icon(self, handler, query):
        if not query.isdigit():
            return handler.send_text(HTTPStatus.NOT_FOUND, "Icon not found", "text/plain")
        name = self.artwork_names[int(query) % len(self.artwork_names)]
        return handler.send_artwork(name)


def first(values, key):
    return values.get(key, [""])[0]


def published_seconds(entry):
    return int(datetime.fromisoformat(entry["published_at"]).timestamp())
