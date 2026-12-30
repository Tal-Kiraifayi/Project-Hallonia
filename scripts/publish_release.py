"""Uploads hallonia.jar to the draft release of a tag, reads it back, and publishes the draft as a prerelease.

    GH_TOKEN=... python scripts/publish_release.py --repo <owner/name> --tag v0.1.0 --commit <full GITHUB_SHA> \
        --jar dist/hallonia.jar --sha256 <the SHA-256 the build job gave>

The release workflow's publish job runs it, from the checked-out commit. The rules, each one tested with a fake:
- The draft is found once, by its tag: exactly one release, a draft, with the prerelease box unchecked.
- From then on only its id counts. Right before every change (each upload, and the last call) the id is read again:
  still a draft, same tag, and the tag still names --commit. If not, it stops and changes nothing.
- An upload goes to that release's own upload URL. An asset of the same name that is there already is read by its
  asset id: the same bytes are reused, other bytes stop the job. Nothing is deleted or overwritten.
- Both assets are read back by their asset ids; the bytes and the SHA-256 must be those given. Right before publishing
  exactly these two assets, by id and name, stand on the draft.
- The last call is the PATCH on the id. The SHA-256 block is added to the notes once only: a retry does not add it twice.
- The token is read from GH_TOKEN, sent only to api.github.com and uploads.github.com, and never printed. A redirect to
  another host (the download of an asset) carries no token.

Exit codes: 0 published; 1 stopped by a rule, the reason printed, nothing published; 2 a call to GitHub failed.
Standard library only.
"""

import argparse
import hashlib
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.github.com"
TOKEN_HOSTS = ("api.github.com", "uploads.github.com")
JAR = "hallonia.jar"
SUM = "hallonia.jar.sha256"
BLOCK_TITLE = "## SHA-256"


class Stop(Exception):
    """A rule says stop. The message is for the person who reads the job's log."""


class CallFailed(Exception):
    pass


# ---- GitHub, behind one small class that the tests replace ------------------------------------------------------

class GitHub:
    """The calls this script makes. Each returns plain data, or None where a thing is not there (404)."""

    def __init__(self, token, opener=None):
        self.token = token
        self.opener = opener or urllib.request.build_opener(_NoTokenOnOtherHosts(token))

    def releases(self, repo):
        found, page = [], 1
        while True:
            batch = self._json("GET", f"{API}/repos/{repo}/releases?per_page=100&page={page}")
            found += batch
            if len(batch) < 100:
                return found
            page += 1

    def release(self, repo, release_id):
        return self._json("GET", f"{API}/repos/{repo}/releases/{release_id}", missing=None)

    def tag_commit(self, repo, tag):
        found = self._json("GET", f"{API}/repos/{repo}/commits/tags/{urllib.parse.quote(tag)}", missing=None)
        return found["sha"] if found else None

    def asset_bytes(self, repo, asset_id):
        return self._call("GET", f"{API}/repos/{repo}/releases/assets/{asset_id}",
                          headers={"Accept": "application/octet-stream"})

    def upload(self, upload_url, name, data):
        base = upload_url.split("{")[0]
        return json.loads(self._call("POST", f"{base}?name={urllib.parse.quote(name)}", data=data,
                                     headers={"Content-Type": "application/octet-stream"}))

    def patch(self, repo, release_id, fields):
        return self._json("PATCH", f"{API}/repos/{repo}/releases/{release_id}", data=fields)

    def _json(self, method, url, data=None, missing="raise"):
        body = None if data is None else json.dumps(data).encode()
        try:
            return json.loads(self._call(method, url, data=body, headers={"Content-Type": "application/json"}))
        except urllib.error.HTTPError as error:
            if error.code in (404, 422) and missing != "raise":
                return missing
            raise CallFailed(f"{method} {url.split('?')[0]}: HTTP {error.code}") from None

    def _call(self, method, url, data=None, headers=None):
        host = urllib.parse.urlsplit(url).hostname
        if host not in TOKEN_HOSTS:
            raise CallFailed(f"refused: {host} is not a host the token may go to")
        sent = {"Authorization": f"Bearer {self.token}", "Accept": "application/vnd.github+json",
                "X-GitHub-Api-Version": "2022-11-28", "User-Agent": "hallonia-release"}
        sent.update(headers or {})
        request = urllib.request.Request(url, data=data, method=method, headers=sent)
        try:
            with self.opener.open(request, timeout=120) as reply:
                return reply.read()
        except urllib.error.URLError as error:
            if isinstance(error, urllib.error.HTTPError):
                raise
            raise CallFailed(f"{method} {url.split('?')[0]}: {type(error.reason).__name__}") from None


class _NoTokenOnOtherHosts(urllib.request.HTTPRedirectHandler):
    """A redirect to a host that is not GitHub's API or upload host carries no token."""

    def __init__(self, token):
        self.token = token

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None and urllib.parse.urlsplit(newurl).hostname not in TOKEN_HOSTS:
            for name in list(new.headers):
                if name.lower() == "authorization":
                    del new.headers[name]
            for name in list(new.unredirected_hdrs):
                if name.lower() == "authorization":
                    del new.unredirected_hdrs[name]
        return new


# ---- the rules --------------------------------------------------------------------------------------------------

def publish(github, repo, tag, commit, jar_bytes, expected_sha256, say=print):
    if hashlib.sha256(jar_bytes).hexdigest() != expected_sha256:
        raise Stop("the jar's SHA-256 is not the one the build job gave")
    release_id = find_the_draft(github, repo, tag)
    say(f"Draft release {release_id} for {tag}.")
    wanted = {JAR: jar_bytes, SUM: f"{expected_sha256}  {JAR}\n".encode()}

    standing = {}
    for name, data in wanted.items():
        draft = still_the_draft(github, repo, release_id, tag, commit)
        foreign = [a["name"] for a in draft["assets"] if a["name"] not in wanted]
        if foreign:
            raise Stop(f"the draft holds other assets ({', '.join(foreign)}). Remove them from the draft by hand "
                       "and run the job again. Nothing was changed.")
        there = [a for a in draft["assets"] if a["name"] == name]
        if there:
            asset = there[0]
            if asset.get("state") != "uploaded":
                raise Stop(f"{name} is on the draft but not complete (state {asset.get('state')}). Remove it by "
                           "hand and run the job again.")
            if github.asset_bytes(repo, asset["id"]) != data:
                raise Stop(f"{name} is on the draft with other bytes than this build's. It was not replaced or "
                           "deleted; remove it by hand if it is wrong, and run the job again.")
            say(f"{name}: already on the draft with the same bytes (asset {asset['id']}).")
        else:
            asset = github.upload(draft["upload_url"], name, data)
            say(f"{name}: uploaded (asset {asset['id']}).")
        standing[name] = asset["id"]

    back = {name: github.asset_bytes(repo, standing[name]) for name in wanted}
    for name, data in wanted.items():
        if back[name] != data:
            raise Stop(f"{name}, read back by its asset id, is not the bytes that were uploaded. Not published.")
    if hashlib.sha256(back[JAR]).hexdigest() != expected_sha256:
        raise Stop("the jar read back does not have the SHA-256 the build job gave. Not published.")

    draft = still_the_draft(github, repo, release_id, tag, commit)
    if sorted((a["id"], a["name"]) for a in draft["assets"]) != sorted((i, n) for n, i in standing.items()):
        raise Stop("the assets on the draft are not exactly the two that were checked. Not published.")
    block = f"\n{BLOCK_TITLE}\n\n```text\n{expected_sha256}  {JAR}\n```\n"
    body = draft.get("body") or ""
    if BLOCK_TITLE in body and block.strip() not in body:
        raise Stop(f"the notes already have a '{BLOCK_TITLE}' part with another hash. Not published.")
    if block.strip() not in body:
        body += block
    github.patch(repo, release_id, {"draft": False, "prerelease": True, "tag_name": tag, "body": body})
    say(f"Published {tag} as a prerelease.")


def find_the_draft(github, repo, tag):
    found = [r for r in github.releases(repo) if r["tag_name"] == tag]
    if len(found) != 1:
        raise Stop(f"expected one release for {tag}, found {len(found)}. Make one draft for the tag.")
    release = found[0]
    if not release["draft"] or release["prerelease"]:
        raise Stop(f"the release for {tag} is not a plain draft (draft: {release['draft']}, prerelease: "
                   f"{release['prerelease']}). If it is published already, there is nothing to do.")
    return release["id"]


def still_the_draft(github, repo, release_id, tag, commit):
    """Read right before a change: the same release, still a draft, the same tag, and the tag on the tested commit."""
    release = github.release(repo, release_id)
    if release is None:
        raise Stop(f"release {release_id} is gone. Nothing more was changed.")
    if release["id"] != release_id or release["tag_name"] != tag or not release["draft"]:
        raise Stop(f"release {release_id} is no longer the draft of {tag} (draft: {release['draft']}, tag: "
                   f"{release['tag_name']}). Nothing more was changed.")
    now = github.tag_commit(repo, tag)
    if now != commit:
        raise Stop(f"the tag {tag} names {now or 'nothing'}, not {commit}. Nothing more was changed.")
    return release


# ---- the command ------------------------------------------------------------------------------------------------

def main(argv, github=None, say=print, environ=None):
    environ = os.environ if environ is None else environ
    arguments = parse_arguments(argv)
    token = environ.get("GH_TOKEN", "")
    if not token and github is None:
        print("GH_TOKEN is not set.", file=sys.stderr)
        return 2
    github = github or GitHub(token)
    try:
        if not re.fullmatch(r"[0-9a-f]{40}", arguments.commit):
            raise Stop("--commit is not a full commit, 40 lowercase hex digits")
        with open(arguments.jar, "rb") as opened:
            jar_bytes = opened.read()
        publish(github, arguments.repo, arguments.tag, arguments.commit, jar_bytes, arguments.sha256, say)
    except Stop as reason:
        print(f"Stopped: {scrub(reason, token)}", file=sys.stderr)
        return 1
    except (CallFailed, OSError) as reason:
        print(f"A call failed: {scrub(reason, token)}", file=sys.stderr)
        return 2
    except Exception as reason:  # whatever it is, the log must not carry the token
        print(f"Failed: {type(reason).__name__}: {scrub(reason, token)}", file=sys.stderr)
        return 2
    return 0


def scrub(message, token):
    text = str(message)
    return text.replace(token, "***") if token else text


def parse_arguments(argv):
    parser = argparse.ArgumentParser(description="Publish the draft release of a tag as a prerelease.")
    parser.add_argument("--repo", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--jar", required=True)
    parser.add_argument("--sha256", required=True)
    return parser.parse_args(argv)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
