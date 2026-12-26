import json
import os
import re
from pathlib import Path
from urllib.request import Request, urlopen


def account(user):
    if user and user.get("type") == "User" and isinstance(user.get("id"), int):
        return user["id"]
    return None


def owner_only(pr, commits, owner_id, tools):
    head = pr["head"].get("repo")
    if not owner_id or account(pr["user"]) != owner_id or not head or head["id"] != pr["base"]["repo"]["id"]:
        return False
    for commit in commits:
        if account(commit["author"]) not in {owner_id, *tools}:
            return False
        for trailer in re.findall(r"^\s*co-authored-by\s*:(.*)$", commit["commit"]["message"], re.I | re.M):
            email = re.search(r"<([^<>]+)>\s*$", trailer)
            if not email or email[1].lower() not in tools.values():
                return False
    return True


def evaluate(pr, commits, comments, version, owner_id=None, tools={}):
    authors = {account(pr["user"])}
    if not commits or len(commits) != pr['commits'] or len({c["sha"] for c in commits}) != pr["commits"]:
        return "failure", "Incomplete commit list. Request maintainer review."
    if owner_only(pr, commits, owner_id, tools):
        return "success", "Owner's own pull request with no external contributors."
    if owner_id and re.fullmatch(r"[a-f0-9]{40}", pr["head"]["sha"]):
        review = f"/cla-review {version} {pr['head']['sha']}"
        if any(account(c["user"]) == owner_id and c["created_at"] == c["updated_at"]
               and c["body"].strip() == review for c in comments):
            return "success", "Owner verified provenance for this SHA. Separate CLA Assistant check required."
    for commit in commits:
        if re.search(r"^\s*co-authored-by\s*:", commit["commit"]["message"], re.I | re.M):
            return "failure", "Resolve co-authorship with the maintainer before merging."
        authors.add(account(commit["author"]))
    if None in authors:
        return "failure", "Unlinked author or automation. Request maintainer review."
    command = "/cla " + version
    confirmed = {account(c["user"]) for c in comments
                 if c["created_at"] == c["updated_at"] and c["body"].strip() == command}
    if authors - confirmed:
        return "failure", f"Each author must read the linked terms and comment {command} once on this PR."
    return "success", "PR confirmed. The separate CLA Assistant check is also required."


def api(path, payload=None):
    url = f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/{path}"
    request = Request(url, headers={
        "Authorization": "Bearer " + os.environ["GH_TOKEN"],
        "Content-Type": "application/json",
    }, data=json.dumps(payload).encode() if payload else None)
    with urlopen(request, timeout=20) as response:
        return json.load(response)


def pages(path):
    for page in range(1, 21):
        chunk = api(f"{path}?per_page=100&page={page}")
        yield from chunk
        if len(chunk) < 100:
            return
    raise RuntimeError("Pagination limit reached")


def dependabot(user):
    return bool(user and user.get("id") == 49699333 and user.get("type") == "Bot"
                and user.get("login") == "dependabot[bot]")


def dependency_update(pr, commits):
    if not dependabot(pr["user"]) or len(commits) != pr["commits"] or not commits:
        return False
    head = pr["head"]
    if not head.get("repo") or head["repo"]["id"] != pr["base"]["repo"]["id"]:
        return False
    if not head["ref"].startswith("dependabot/") or commits[-1]["sha"] != head["sha"]:
        return False
    for entry in commits:
        if not dependabot(entry["author"]) or len(entry["parents"]) != 1:
            return False
        if not entry["commit"]["verification"]["verified"] or entry["committer"] is None:
            return False
        if entry["committer"]["login"] != "web-flow" or re.search(
                r"^\s*co-authored-by\s*:", entry["commit"]["message"], re.I | re.M):
            return False
        change = api("commits/" + entry["sha"])
        if not change["files"] or len(change["files"]) >= 30:
            return False
        for file in change["files"]:
            name = file["filename"]
            if file["status"] != "modified" or not file.get("patch"):
                return False
            lines = file["patch"].splitlines()
            old = [line[1:] for line in lines if line.startswith("-")]
            new = [line[1:] for line in lines if line.startswith("+")]
            if not old or len(old) != file["deletions"] or len(new) != file["additions"] or len(old) != len(new):
                return False
            if name == "gradle/libs.versions.toml":
                pattern = r'([\w.-]+\s*=\s*")\d[\w.+-]*"'
            elif re.fullmatch(r"\.github/workflows/[\w.-]+\.ya?ml", name):
                pattern = r"(\s*(?:-\s+)?uses:\s+[\w./-]+@)v?\d[\w.-]*"
            else:
                return False
            for before, after in zip(old, new):
                left, right = re.fullmatch(pattern, before), re.fullmatch(pattern, after)
                if not left or not right or left[1] != right[1]:
                    return False
    return True


def welcome(number, config, comments):
    version = config["version"]
    marker = f"<!-- cla-welcome-{version} -->"
    if any(c["user"] and c["user"]["id"] == 41898282 and marker in c["body"] for c in comments):
        return
    body = f"""Thanks for contributing to {config['repo']}!

1. Read the [CLA {version}]({config['terms']}) and [privacy notice]({config['privacy']}).
2. [Sign through CLA Assistant](https://cla-assistant.io/{config['repo']}?pullRequest={number}) once per version.
3. Each contributor should post the following as a **separate, unedited comment** on this PR:

```text
/cla {version}
```

No need to repeat it for later commits on this PR. If an employer or client owns rights, see [CONTRIBUTING](https://github.com/{config['repo']}/blob/master/CONTRIBUTING.md) first. Please keep personal details out of comments.
{marker}"""
    api(f"issues/{int(number)}/comments", {"body": body})


def check(number, config):
    if config["repo"] != os.environ["GITHUB_REPOSITORY"]:
        raise ValueError("Wrong project")
    path = f"pulls/{int(number)}"
    pr = api(path)
    if pr["state"] != "open":
        return
    sha = pr["head"]["sha"]
    version = config["version"]

    prefix = "https://github.com/" + config["repo"] + "/blob/"
    pinned = re.fullmatch(re.escape(prefix) + r"[0-9a-f]{40}/CLA\.md", config["terms"])

    def status(state, description):
        api(f"statuses/{sha}", dict(context="CLA / PR confirmation " + version,
                                   state=state, description=description,
                                   **({"target_url": config["terms"]} if pinned else {})))

    status("pending", "Checking current PR authors and confirmations")
    try:
        if not re.fullmatch(re.escape(prefix) + r"[0-9a-f]{40}/CONTRIBUTOR_PRIVACY\.md", config["privacy"]):
            raise ValueError("Pin the contributor privacy notice before activation")
        if not pinned:
            raise ValueError("Pin the published terms before activation")
        linked = pages(f"commits/{sha}/pulls")
        if any(other["state"] == "open" and other["number"] != int(number)
               and other["head"]["sha"] == sha for other in linked):
            status("failure", "Multiple open PRs share this head. Use a distinct commit per PR.")
            return
        commits = list(pages(path + "/commits"))
        comments = list(pages(f"issues/{int(number)}/comments"))
        if dependency_update(pr, commits):
            result = "success", "Verified Dependabot version update."
        else:
            result = evaluate(pr, commits, comments, version, int(config["owner_id"]),
                              {int(k): v.lower() for k, v in config["tools"].items()})
        if api(path)["head"]["sha"] != sha:
            return
        status(*result)
        if result[0] == "failure" and account(pr["user"]) is not None:
            welcome(number, config, comments)
    except Exception:
        status("error", "Could not verify the PR. Retry after resolving the error.")
        raise


if __name__ == "__main__":
    check(os.environ["PR_NUMBER"], json.loads(Path(__file__).with_name("gate.json").read_text()))
