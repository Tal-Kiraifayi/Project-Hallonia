"""Tests for publish_release, with a fake GitHub that records every change it is asked to make.

    python scripts/test_publish_release.py

Each rule of the script has a test that fails if the rule is taken out. The fake can run a function just before a
named call, to make something happen between two steps (a hand publishing the draft, a tag moving).
"""

import contextlib
import email.message
import hashlib
import io
import json
import sys
import tempfile
import unittest
import urllib.response
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import publish_release as pub  # noqa: E402  (the path line above has to come first)

REPO, TAG = "owner/project", "v0.1.0"
COMMIT = "a" * 40
MOVED = "b" * 40
JAR = b"the jar's bytes"
SHA = hashlib.sha256(JAR).hexdigest()
SUM = f"{SHA}  hallonia.jar\n".encode()
TOKEN = "ghs_CANARY_token_value"


class Fake:
    """A GitHub with one release for TAG (id 7), a draft with no asset, and the tag on COMMIT."""

    def __init__(self):
        self.releases_by_id = {7: self.new_release(7, TAG)}
        self.tags = {TAG: COMMIT}
        self.blobs = {}
        self.next_asset = 100
        self.writes = []
        self.before = {}
        self.reads = []

    @staticmethod
    def new_release(release_id, tag, draft=True, prerelease=False, body="Notes."):
        return {"id": release_id, "tag_name": tag, "draft": draft, "prerelease": prerelease, "body": body,
                "assets": [], "upload_url": f"https://uploads.github.com/repos/{REPO}/releases/{release_id}/assets{{?name}}"}

    def put_asset(self, release_id, name, data, state="uploaded"):
        self.next_asset += 1
        self.releases_by_id[release_id]["assets"].append({"id": self.next_asset, "name": name, "state": state})
        self.blobs[self.next_asset] = data
        return {"id": self.next_asset, "name": name, "state": state}

    def event(self, name):
        action = self.before.pop(name, None)
        if action:
            action()

    # the calls the script makes
    def releases(self, repo):
        self.event("releases")
        return [dict(r) for r in self.releases_by_id.values()]

    def release(self, repo, release_id):
        self.event("release")
        found = self.releases_by_id.get(release_id)
        return None if found is None else {**found, "assets": [dict(a) for a in found["assets"]]}

    def tag_commit(self, repo, tag):
        self.event("tag_commit")
        return self.tags.get(tag)

    def asset_bytes(self, repo, asset_id):
        self.event("asset_bytes")
        return self.blobs[asset_id]

    def upload(self, upload_url, name, data):
        self.event("upload")
        release_id = int(upload_url.split("/releases/")[1].split("/")[0])
        self.writes.append(("upload", release_id, name))
        return self.put_asset(release_id, name, data)

    def patch(self, repo, release_id, fields):
        self.event("patch")
        self.writes.append(("patch", release_id, fields))
        self.releases_by_id[release_id].update(draft=fields["draft"], prerelease=fields["prerelease"],
                                               body=fields["body"])


def run(fake, jar=JAR, sha=SHA, commit=COMMIT):
    said = []
    try:
        pub.publish(fake, REPO, TAG, commit, jar, sha, said.append)
    except pub.Stop as reason:
        return str(reason), said
    return None, said


class TheGoodWay(unittest.TestCase):
    def test_both_assets_go_up_and_the_draft_is_published_as_a_prerelease(self):
        fake = Fake()
        stopped, _ = run(fake)
        self.assertIsNone(stopped)
        release = fake.releases_by_id[7]
        self.assertEqual([("upload", 7, "hallonia.jar"), ("upload", 7, "hallonia.jar.sha256"), "patch"],
                         [w if w[0] == "upload" else "patch" for w in fake.writes])
        self.assertEqual((False, True), (release["draft"], release["prerelease"]))
        self.assertEqual({"hallonia.jar": JAR, "hallonia.jar.sha256": SUM},
                         {a["name"]: fake.blobs[a["id"]] for a in release["assets"]})
        self.assertEqual(1, release["body"].count(SHA))

    def test_a_jar_that_is_not_the_one_the_build_gave_stops_before_anything(self):
        fake = Fake()
        stopped, _ = run(fake, jar=b"another jar")
        self.assertIn("SHA-256", stopped)
        self.assertEqual([], fake.writes)


class FindingTheDraft(unittest.TestCase):
    def test_two_releases_for_one_tag_stop_it(self):
        fake = Fake()
        fake.releases_by_id[8] = fake.new_release(8, TAG)
        self.assertIn("found 2", run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_no_release_for_the_tag_stops_it(self):
        fake = Fake()
        fake.releases_by_id[7]["tag_name"] = "v9.9.9"
        self.assertIn("found 0", run(fake)[0])

    def test_a_draft_with_the_prerelease_box_ticked_stops_it(self):
        fake = Fake()
        fake.releases_by_id[7]["prerelease"] = True
        self.assertIn("not a plain draft", run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_a_published_release_stops_it(self):
        fake = Fake()
        fake.releases_by_id[7]["draft"] = False
        self.assertIn("not a plain draft", run(fake)[0])


class ChangedBetweenSteps(unittest.TestCase):
    def test_a_draft_published_by_hand_before_the_second_upload_stops_it_with_nothing_more_changed(self):
        fake = Fake()
        original = fake.upload

        def upload_then_publish_by_hand(url, name, data):
            asset = original(url, name, data)
            fake.releases_by_id[7]["draft"] = False
            return asset

        fake.upload = upload_then_publish_by_hand
        self.assertIn("no longer the draft", run(fake)[0])
        self.assertEqual([("upload", 7, "hallonia.jar")], fake.writes)

    def test_a_draft_published_by_hand_before_the_last_call_stops_it(self):
        fake = Fake()
        original = fake.asset_bytes
        calls = []

        def read(repo, asset_id):
            calls.append(asset_id)
            if len(calls) == 2:  # the second read back is the last read before the final look at the draft
                fake.releases_by_id[7]["draft"] = False
            return original(repo, asset_id)

        fake.asset_bytes = read
        self.assertIn("no longer the draft", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])

    def test_a_draft_that_is_gone_stops_it(self):
        fake = Fake()
        first = fake.release
        count = []

        def gone_second_time(repo, release_id):
            count.append(1)
            if len(count) == 2:
                fake.releases_by_id.pop(7)
            return first(repo, release_id)

        fake.release = gone_second_time
        self.assertIn("is gone", run(fake)[0])
        self.assertEqual([("upload", 7, "hallonia.jar")], fake.writes)

    def test_a_draft_replaced_by_another_for_the_tag_is_not_touched(self):
        fake = Fake()
        first = fake.release
        seen = []

        def release(repo, release_id):
            seen.append(release_id)
            if len(seen) == 2:  # between the first upload and the second: the draft is deleted, another made
                fake.releases_by_id.pop(7)
                fake.releases_by_id[9] = fake.new_release(9, TAG)
            return first(repo, release_id)

        fake.release = release
        self.assertIn("is gone", run(fake)[0])
        self.assertEqual([("upload", 7, "hallonia.jar")], fake.writes)
        self.assertEqual([], fake.releases_by_id[9]["assets"])

    def test_the_draft_changing_its_tag_stops_it(self):
        fake = Fake()
        first = fake.release
        seen = []

        def release(repo, release_id):
            seen.append(1)
            if len(seen) == 2:
                fake.releases_by_id[7]["tag_name"] = "v0.2.0"
            return first(repo, release_id)

        fake.release = release
        self.assertIn("no longer the draft", run(fake)[0])


class TheTag(unittest.TestCase):
    def test_a_tag_moved_before_the_first_upload_stops_it_with_no_change(self):
        fake = Fake()
        fake.tags[TAG] = MOVED
        self.assertIn(MOVED, run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_a_tag_gone_stops_it(self):
        fake = Fake()
        del fake.tags[TAG]
        self.assertIn("names nothing", run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_a_tag_moved_just_before_publishing_stops_it_before_the_patch(self):
        fake = Fake()
        original = fake.asset_bytes
        calls = []

        def read(repo, asset_id):
            calls.append(1)
            if len(calls) == 2:  # the last read of the readback; the final look comes after it
                fake.tags[TAG] = MOVED
            return original(repo, asset_id)

        fake.asset_bytes = read
        self.assertIn(MOVED, run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])
        self.assertTrue(fake.releases_by_id[7]["draft"])


class ARetry(unittest.TestCase):
    def test_after_one_of_two_uploads_the_same_bytes_are_reused_and_it_finishes(self):
        fake = Fake()
        fake.put_asset(7, "hallonia.jar", JAR)
        stopped, said = run(fake)
        self.assertIsNone(stopped)
        self.assertEqual([("upload", 7, "hallonia.jar.sha256")], [w for w in fake.writes if w[0] == "upload"])
        self.assertTrue(any("already on the draft with the same bytes" in line for line in said))
        self.assertFalse(fake.releases_by_id[7]["draft"])

    def test_after_both_uploads_nothing_is_uploaded_again(self):
        fake = Fake()
        fake.put_asset(7, "hallonia.jar", JAR)
        fake.put_asset(7, "hallonia.jar.sha256", SUM)
        self.assertIsNone(run(fake)[0])
        self.assertEqual(["patch"], [w[0] for w in fake.writes])

    def test_an_asset_of_the_name_with_other_bytes_stops_it_and_is_left_as_it_is(self):
        fake = Fake()
        old = fake.put_asset(7, "hallonia.jar", b"an older jar")
        stopped, _ = run(fake)
        self.assertIn("other bytes", stopped)
        self.assertEqual([], fake.writes)
        self.assertEqual(b"an older jar", fake.blobs[old["id"]])
        self.assertEqual([old["id"]], [a["id"] for a in fake.releases_by_id[7]["assets"]])

    def test_an_asset_not_fully_uploaded_stops_it(self):
        fake = Fake()
        fake.put_asset(7, "hallonia.jar", JAR, state="starter")
        self.assertIn("not complete", run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_the_hash_is_added_to_the_notes_once_only(self):
        fake = Fake()
        self.assertIsNone(run(fake)[0])
        body = fake.releases_by_id[7]["body"]
        fake.releases_by_id[7].update(draft=True, prerelease=False)  # the patch is taken to have failed to answer
        self.assertIsNone(run(fake)[0])
        self.assertEqual(body, fake.releases_by_id[7]["body"])
        self.assertEqual(1, body.count(SHA))

    def test_notes_with_another_hash_block_stop_it(self):
        fake = Fake()
        fake.releases_by_id[7]["body"] = "Notes.\n\n## SHA-256\n\n```text\n" + "0" * 64 + "  hallonia.jar\n```\n"
        self.assertIn("another hash", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])


class WhatStandsOnTheDraft(unittest.TestCase):
    def test_a_foreign_asset_stops_it_with_nothing_changed(self):
        fake = Fake()
        fake.put_asset(7, "hallonia-checks.jar", b"the checks")
        self.assertIn("other assets", run(fake)[0])
        self.assertEqual([], fake.writes)

    def test_a_foreign_asset_that_appears_before_publishing_stops_it(self):
        fake = Fake()
        original = fake.asset_bytes
        calls = []

        def read(repo, asset_id):
            calls.append(1)
            if len(calls) == 2:
                fake.put_asset(7, "extra.txt", b"x")
            return original(repo, asset_id)

        fake.asset_bytes = read
        self.assertIn("not exactly the two", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])

    def test_an_asset_replaced_after_the_readback_stops_it(self):
        fake = Fake()
        original = fake.asset_bytes
        calls = []

        def read(repo, asset_id):
            calls.append(1)
            if len(calls) == 2:
                release = fake.releases_by_id[7]
                release["assets"][0] = {"id": 999, "name": "hallonia.jar", "state": "uploaded"}
            return original(repo, asset_id)

        fake.asset_bytes = read
        self.assertIn("not exactly the two", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])

    def test_bytes_that_read_back_differently_stop_it(self):
        fake = Fake()
        original = fake.upload

        def corrupt(url, name, data):
            return original(url, name, data + b"!")

        fake.upload = corrupt
        self.assertIn("read back", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])


    def test_a_hash_file_that_reads_back_differently_stops_it(self):
        fake = Fake()
        original = fake.upload

        def corrupt_the_hash_file(url, name, data):
            return original(url, name, data + b"!" if name.endswith(".sha256") else data)

        fake.upload = corrupt_the_hash_file
        self.assertIn("hallonia.jar.sha256, read back", run(fake)[0])
        self.assertNotIn("patch", [w[0] for w in fake.writes])


class TheToken(unittest.TestCase):
    def main(self, fake, token=TOKEN):
        with tempfile.TemporaryDirectory() as folder:
            jar = Path(folder) / "hallonia.jar"
            jar.write_bytes(JAR)
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                status = pub.main(["--repo", REPO, "--tag", TAG, "--commit", COMMIT, "--jar", str(jar),
                                   "--sha256", SHA], github=fake, say=print, environ={"GH_TOKEN": token})
            return status, out.getvalue() + err.getvalue()

    def test_a_good_run_prints_no_token_and_exits_0(self):
        status, text = self.main(Fake())
        self.assertEqual(0, status)
        self.assertNotIn(TOKEN, text)

    def test_a_stop_exits_1_and_prints_no_token(self):
        fake = Fake()
        del fake.tags[TAG]
        status, text = self.main(fake)
        self.assertEqual(1, status)
        self.assertNotIn(TOKEN, text)

    def test_an_error_that_carries_the_token_is_printed_without_it(self):
        fake = Fake()

        def boom(repo):
            raise RuntimeError(f"Bearer {TOKEN} was refused")

        fake.releases = boom
        status, text = self.main(fake)
        self.assertEqual(2, status)
        self.assertNotIn(TOKEN, text)
        self.assertIn("***", text)

    def test_the_token_goes_to_github_hosts_only(self):
        github = pub.GitHub(TOKEN, opener=object())
        with self.assertRaises(pub.CallFailed):
            github._call("GET", "https://objects.example.com/asset")

    def test_a_redirect_is_followed_without_the_token(self):
        """Through the real opener, with only the network replaced."""
        asked = []

        class Network(urllib.request.HTTPSHandler):
            def https_open(self, request):
                asked.append((request.host, request.get_header("Authorization")))
                first = len(asked) == 1
                headers = email.message.Message()
                if first:
                    headers["Location"] = "https://objects.example.com/blob"
                reply = urllib.response.addinfourl(io.BytesIO(b"" if first else b"jar"), headers, request.full_url,
                                                   302 if first else 200)
                reply.msg = "Found" if first else "OK"
                return reply

        github = pub.GitHub(TOKEN, opener=urllib.request.build_opener(Network()))
        self.assertEqual(github.asset_bytes("o/r", 7), b"jar")
        self.assertEqual(asked, [("api.github.com", f"Bearer {TOKEN}"), ("objects.example.com", None)])

    def test_the_tag_is_read_through_refs_tags_so_an_annotated_tag_works_too(self):
        """GitHub answers 422 for commits/tags/<tag> with an annotated tag; commits/refs/tags/<tag> gives the commit."""
        asked = []

        class Network(urllib.request.HTTPSHandler):
            def https_open(self, request):
                asked.append(request.full_url)
                headers = email.message.Message()
                if "/commits/refs/tags/" not in request.full_url:
                    refused = urllib.response.addinfourl(io.BytesIO(b"{}"), headers, request.full_url, 422)
                    refused.msg = "Unprocessable Entity"
                    return refused
                reply = urllib.response.addinfourl(io.BytesIO(json.dumps({"sha": COMMIT}).encode()), headers,
                                                   request.full_url, 200)
                reply.msg = "OK"
                return reply

        github = pub.GitHub(TOKEN, opener=urllib.request.build_opener(Network()))
        self.assertEqual(COMMIT, github.tag_commit(REPO, TAG))
        self.assertEqual([f"https://api.github.com/repos/{REPO}/commits/refs/tags/{TAG}"], asked)

    def test_the_token_goes_over_https_to_githubs_own_port_only(self):
        for url in ("http://api.github.com/x", "https://api.github.com:8443/x", "https://api.github.com.example.com/x",
                    "https://example.com/x"):
            self.assertFalse(pub.may_carry_the_token(url), url)
        self.assertTrue(pub.may_carry_the_token("https://uploads.github.com/x"))

    def test_no_token_and_no_fake_exits_2(self):
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(2, pub.main(["--repo", REPO, "--tag", TAG, "--commit", COMMIT, "--jar", "x",
                                          "--sha256", SHA], environ={}))

    def test_a_commit_that_is_not_40_hex_stops_it(self):
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(1, pub.main(["--repo", REPO, "--tag", TAG, "--commit", "abc", "--jar", "x",
                                          "--sha256", SHA], github=Fake(), environ={"GH_TOKEN": TOKEN}))


if __name__ == "__main__":
    unittest.main()
