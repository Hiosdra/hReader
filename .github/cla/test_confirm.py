import os
import unittest
from unittest.mock import patch

import confirm

user = {"type": "User", "id": 42}
pr = {"head": {"sha": "abc"}, "state": "open", "commits": 1, "user": user}
commit = {"sha": "abc", "author": user, "commit": {"message": "Fix"}}
comment = {"body": "/cla 0.1.0", "created_at": "t", "updated_at": "t", "user": user}
config = {"tools": {"9": "tool@x.test"}, "owner_id": "71", "privacy": "https://github.com/a/b/blob/" + "a"*40 + "/CONTRIBUTOR_PRIVACY.md", "version": "0.1.0", "repo": "a/b", "terms": "https://github.com/a/b/blob/" + "a"*40 + "/CLA.md"}


class Confirmation(unittest.TestCase):
    def verify(self, commits, comments, expected="failure", version="0.1.0"):
        self.assertEqual(confirm.evaluate(pr, commits, comments, version)[0], expected)

    def test_exact_unedited_current_comment(self):
        self.verify([commit], [comment], "success")
        self.verify([commit], [])
        self.verify([commit], [comment], version="0.2.0")
        for change in ({"body": "> /cla 0.1.0"}, {"updated_at": "later"}, {"user": dict(user, id=43)}):
            self.verify([commit], [comment | change])

    def test_owner_review(self):
        head = "b" * 40
        current = dict(pr, head={"sha": head})
        bot = dict(commit, author=dict(user, type="Bot"))
        review = dict(comment, body="/cla-review 0.1.0 " + head, user=dict(user, id=71))
        def result(c, request=current, commits=None):
            return confirm.evaluate(request, [bot] if commits is None else commits, [c], "0.1.0", 71)[0]
        self.assertEqual(result(review), "success")
        self.assertEqual(result(review, dict(pr, head={"sha": "c" * 40})), "failure")
        self.assertEqual(result(review, commits=[]), "failure")
        for change in ({"user": user}, {"updated_at": "later"}, {"user": dict(review["user"], type="Bot")},
                       {"body": "/cla-review 0.2.0 " + head}, {"body": review["body"][:-1]}):
            self.assertEqual(result(review | change), "failure")

    def test_owner_only(self):
        owner, tool = dict(user, id=71), dict(user, id=9)
        base = {"repo": {"id": 5}}
        own = dict(pr, user=owner, base=base, head={"sha": "abc", "repo": {"id": 5}})
        made = dict(commit, author=tool, commit={"message": "Fix\n\nCo-Authored-By: Tool <TOOL@x.test>"})
        def result(request=own, change=made):
            return confirm.evaluate(request, [change], [], "0.1.0", 71, {9: "tool@x.test"})[0]
        self.assertEqual(result(), "success")
        self.assertEqual(result(change=dict(commit, author=owner)), "success")
        for request in (dict(own, user=user), dict(own, user=tool), dict(own, head={"sha": "abc", "repo": {"id": 6}}),
                        dict(own, head={"sha": "abc", "repo": None})):
            self.assertEqual(result(request), "failure")
        for change in (commit, dict(commit, author=None), dict(commit, author=dict(tool, type="Bot")),
                       dict(made, commit={"message": "Fix\nCo-authored-by: X <x@x.test>"}),
                       dict(made, commit={"message": "Fix\nCo-authored-by: tool@x.test"})):
            self.assertEqual(result(change=change), "failure")

    @patch.dict(os.environ, GITHUB_REPOSITORY="a/b")
    def test_unpinned_privacy(self):
        with patch.object(confirm, "api", side_effect=[pr, {}, {}]) as api:
            with self.assertRaises(ValueError):
                confirm.check(7, dict(config, privacy="UNPUBLISHED"))
            self.assertEqual(api.call_args.args[1]["state"], "error")

    def test_authors(self):
        second = dict(user, id=43)
        self.verify([dict(commit, author=second)], [comment])
        self.verify([dict(commit, author=second)], [comment, dict(comment, user=second)], "success")
        self.verify([dict(commit, author=None)], [comment])
        self.verify([dict(commit, author=dict(user, type="Bot"))], [comment])
        self.verify([dict(commit, commit={"message": "Fix\nCo-authored-by: X"})], [comment])
        self.verify([], [comment])

    @patch.dict(os.environ, GITHUB_REPOSITORY="a/b")
    def test_unpublished_or_wrong_document(self):
        for terms in ("UNPUBLISHED", config["terms"].replace("a/b", "other/repo"),
                      config["terms"].replace("CLA.md", "other.md")):
            with patch.object(confirm, "api", side_effect=[pr, {}, {}]) as api:
                with self.assertRaises(ValueError):
                    confirm.check(7, dict(config, terms=terms))
                payload = api.call_args.args[1]
                self.assertEqual(payload["state"], "error")
                self.assertNotIn("target_url", payload)

    @patch.dict(os.environ, GITHUB_REPOSITORY="a/b")
    def test_status(self):
        for shared, changed, expected in [(False, False, "success"), (True, False, "failure"), (False, True, "pending")]:
            states = []
            def fake(path, payload=None):
                if payload:
                    self.assertEqual(path, "statuses/abc")
                    states.append(payload["state"])
                elif path == "pulls/7":
                    return dict(pr, head={"sha": "def"}) if changed and states else pr
                elif path.startswith("commits/abc/pulls?"):
                    return [dict(pr, number=8)] if shared else []
                elif path.startswith("pulls/7/commits?"):
                    return [commit]
                elif path.startswith("issues/7/comments?"):
                    return [comment]
                else:
                    self.fail(path)
            with patch.object(confirm, "api", fake):
                confirm.check(7, config)
            self.assertEqual(states[-1], expected)


if __name__ == "__main__":
    unittest.main()
