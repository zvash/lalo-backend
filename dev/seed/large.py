#!/usr/bin/env python3
"""Build a resumable local search dataset using the public API (TRD 14.8)."""
import hashlib
import http.client
import json
import math
import os
import random
import re
import sys
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import urlencode, urlsplit

ADMIN_USER = "admin"
ADMIN_PASSWORD = "admin"
ROOT = Path(__file__).resolve().parents[2]
API = os.getenv("API", "http://localhost:8080")
KEYCLOAK = os.getenv("KEYCLOAK", "http://localhost:8180")
MAILPIT = os.getenv("MAILPIT", "http://localhost:8025")
MANAGEMENT = os.getenv("MANAGEMENT", "http://localhost:8081")
SEARCH = os.getenv("SEARCH", "http://localhost:9200")
ACCOUNTS = 499
GROUP_SIZES = [5, 10, 20, 50, 100] * 10
DIRECT_PAIRS = 200
GROUP_MESSAGES, DIRECT_MESSAGES = 40_000, 10_000
try:
    RATE = float(os.environ.get("SEED_RATE", "50"))
except ValueError:
    sys.exit("SEED_RATE must be positive.")
PASSWORD = "Local-dev-pass-1"


class SeedError(Exception):
    """Only fixed labels and numeric status codes are safe to print."""


def require_loopback(*addresses):
    for url in addresses:
        if not re.fullmatch(r"http://(localhost|127\.0\.0\.1):[1-9]\d{0,4}", url) or urlsplit(url).port is None:
            raise SeedError("Use loopback services only.")


def request(base, path, method="GET", data=None, token=None, key=None, form=False):
    # No proxies or redirects. Never pass credentials or links to a second host.
    url = urlsplit(base)
    headers = {}
    if token:
        headers["Authorization"] = "Bearer " + token
    if key:
        headers["Idempotency-Key"] = key
    body = None
    if data is not None:
        headers["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
        body = (urlencode(data) if form else json.dumps(data)).encode()
    for attempt in range(6):
        connection = http.client.HTTPConnection(url.hostname, url.port, timeout=30)
        try:
            connection.request(method, path, body, headers)
            reply = connection.getresponse()
            raw = reply.read()
            if reply.status != 429:
                return reply.status, json.loads(raw) if raw else {}
            delay = int(reply.getheader("Retry-After", "1"))
        finally:
            connection.close()
        if attempt < 5:
            time.sleep(max(1, delay))
    raise SeedError("Rate limit retries exhausted.")


def checked(result, operation):
    status, data = result
    if not 200 <= status < 300:
        raise SeedError(f"{operation} failed (HTTP {status}).")
    return data


@dataclass(repr=False)
class Account:
    email: str
    username: str = ""
    nickname: str = ""
    user_id: str = ""
    token: str = ""
    lock: threading.Lock = field(default_factory=threading.Lock)

    def login(self, old, admin=False):
        with self.lock:
            if old == self.token:
                realm, client, password = ("master", "admin-cli", ADMIN_PASSWORD) if admin else (
                    "comms", "comms-dev-cli", PASSWORD)
                data = dict(client_id=client, username=self.email, password=password, grant_type="password")
                result = request(KEYCLOAK, f"/realms/{realm}/protocol/openid-connect/token", "POST", data, form=True)
                self.token = checked(result, "Sign-in")["access_token"]
            return self.token

    def call(self, path, method="GET", data=None, idempotent=False, admin=False):
        key = str(uuid.uuid4()) if idempotent else None
        base, prefix = (KEYCLOAK, "/admin/realms/comms/") if admin else (API, "/v1/")
        token = self.token or self.login("", admin)
        for _ in range(2):
            result = request(base, prefix + path, method, data, token, key)
            if result[0] != 401:
                break
            token = self.login(token, admin)
        if admin and result[0] == 409:
            return None
        return checked(result, "Account setup" if admin else "API request")

    def pages(self, path):
        cursor = ""
        while True:
            page = self.call(path + ("&" if "?" in path else "?") + "limit=100" + cursor)
            yield from page["items"]
            if not page["nextCursor"]:
                return
            cursor = "&cursor=" + page["nextCursor"]


def report(label, changed):
    print(label + ": " + (str(changed) if changed else "nothing to do"), flush=True)


def ensure_org(owner, name, slug):
    for org in owner.pages("orgs"):
        if org["slug"] == slug:
            if org["role"] != "OWNER" or org["name"] != name:
                raise SeedError("Unexpected organization.")
            report("Organization", 0)
            return org["id"]
    result = owner.call("orgs", "POST", dict(name=name, slug=slug), True)
    report("Organization", 1)
    return result["id"]


def accounts(words):
    names = words["names"]
    for i in range(ACCOUNTS):
        name = names[i % len(names)]
        stem = name["username"] + "." + chr(97 + i // len(names) % 26)
        suffix = i // (26 * len(names)) + 1
        yield Account(f"load-{i+1:03}@load.test", stem if suffix == 1 else f"{stem}-{suffix}",
                      "" if i % 10 == 0 else name["nickname"])


def ensure_keycloak_accounts(words):
    admin = Account(ADMIN_USER)
    people = list(accounts(words))
    existing = {row["email"] for row in admin.call("users?search=load.test&max=1000", admin=True)
                if row.get("enabled") and row.get("emailVerified") and "email" in row}
    created = 0
    for person in people:
        if person.email in existing:
            continue
        data = dict(email=person.email, username=person.email, enabled=True, emailVerified=True,
                    firstName="Load", lastName="Tester",
                    credentials=[dict(type="password", value=PASSWORD, temporary=False)])
        if admin.call("users", "POST", data, admin=True) is not None:
            created += 1
    report("Accounts", created)
    return people


def accept(person, org):
    query = urlencode({"query": "to:" + person.email})
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        mail = checked(request(MAILPIT, "/api/v1/search?" + query), "Mailbox")
        for item in mail["messages"]:
            message = checked(request(MAILPIT, "/api/v1/message/" + item["ID"]), "Mail")
            found = re.search(r"#([A-Za-z0-9_-]{43})(?:\s|$)", message["Text"])
            if not found or "Search Load" not in message["Text"]:
                continue
            result = person.call("invitations/" + found[1] + "/accept", "POST", {"username": person.username})
            if result["id"] != org:
                raise SeedError("Unexpected invitation.")
            return
        time.sleep(0.5)
    raise SeedError("Invitation delivery timed out.")


def members(owner, workspace):
    return {row["details"]["email"].lower(): row for row in owner.pages(f"workspaces/{workspace}/members?status=ACTIVE")}


def ensure_members(owner, org, workspace, people):
    rows = members(owner, workspace)
    missing = [p for p in people if p.email not in rows]
    for start in range(0, len(missing), 50):
        batch = missing[start:start + 50]
        owner.call(f"orgs/{org}/invitations", "POST", dict(emails=[p.email for p in batch], role="MEMBER"), True)
        with ThreadPoolExecutor(4) as pool:
            list(pool.map(lambda p: accept(p, org), batch))
        report("Joined", start + len(batch))
    if missing:
        rows = members(owner, workspace)
    if len(rows) != ACCOUNTS + 1:
        raise SeedError("Unexpected member count.")
    report("Memberships", len(missing))
    return rows


def ensure_names(workspace, people, rows):
    changed = 0
    for person in people:
        row = rows[person.email]
        person.user_id = row["userId"]
        if row["username"] != person.username or (row.get("nickname") or "") != person.nickname:
            person.call(f"workspaces/{workspace}/members/me", "PATCH", dict(username=person.username, nickname=person.nickname))
            changed += 1
    report("Names", changed)


@dataclass(repr=False)
class Conversation:
    key: str
    id: str
    users: list
    lines: int


def ensure_groups(workspace, people):
    base = f"workspaces/{workspace}/conversations"
    groups, offset, created = [], 0, 0
    for i, size in enumerate(GROUP_SIZES):
        users = [people[j % len(people)] for j in range(offset, offset + size)]
        offset += size
        creator = users[-1]
        name = f"Load group {i+1:02}"
        matches = [g for g in creator.pages(base + "?kind=GROUP") if g["name"] == name]
        if len(matches) > 1:
            raise SeedError("Ambiguous group.")
        if matches:
            group = matches[0]
            actual = {m["userId"] for m in creator.pages(base + "/" + group["id"] + "/members")}
            if actual != {p.user_id for p in users}:
                raise SeedError("Unexpected group membership.")
        else:
            group = creator.call(base + "/groups", "POST", dict(name=name, memberIds=[
                p.user_id for p in users[:-1]]), True)
            created += 1
        groups.append(Conversation(f"group-{i}", group["id"], users, GROUP_MESSAGES // len(GROUP_SIZES)))
    report("Groups", created)
    return groups


def ensure_dms(workspace, people):
    result, created = [], 0
    base = f"workspaces/{workspace}/conversations"
    for i in range(DIRECT_PAIRS):
        left, right = people[i], people[i + DIRECT_PAIRS]
        dm = next((c for c in left.pages(base + "?kind=DIRECT") if c["otherUserId"] == right.user_id), None)
        if dm is None:
            dm = left.call(base + "/direct", "POST", dict(userId=right.user_id))
            created += 1
        result.append(Conversation(f"direct-{i}", dm["id"], [left, right], DIRECT_MESSAGES // DIRECT_PAIRS))
    report("DMs", created)
    return result


def metric(name):
    result = checked(request(MANAGEMENT, "/actuator/metrics/comms.events." + name), "Listener metrics")
    value = result["measurements"][0]["value"]
    if not math.isfinite(value):
        raise SeedError("Invalid listener metric.")
    if result.get("baseUnit") == "milliseconds":
        value /= 1000
    return value


class TokenBucket:
    """One shared slot. A long pause never authorizes a burst."""
    def __init__(self, rate):
        self.rate = rate
        self.lock = threading.Lock()
        self.next = time.monotonic()
        self.sent = 0
        self.rejected = metric("rejected")

    def take(self):
        with self.lock:
            if self.sent and self.sent % 1000 == 0:
                watch_listeners(self)
            time.sleep(max(0, self.next - time.monotonic()))
            self.next = time.monotonic() + 1 / self.rate
            self.sent += 1


def watch_listeners(bucket):
    rejected = metric("rejected")
    age = metric("outstanding.age")
    if rejected > bucket.rejected or age > 30:
        while metric("outstanding.age") >= 5:
            time.sleep(2)
        bucket.rate *= 0.8
    bucket.rejected = rejected
    print(f"Sent {bucket.sent}, rejected {rejected:g}, oldest {age:.1f}s, rate {bucket.rate:g}", flush=True)


def message_id(workspace, conversation, line):
    value = f"{workspace}:{conversation.key}:{line}".encode()
    return str(uuid.UUID(bytes=hashlib.sha256(value).digest()[:16], version=4))


def message(words, key):
    rng = random.Random(key)
    language = rng.random()
    if language < .10:
        return rng.choice(words["persian"])
    if language < .15:
        return rng.choice(words["arabic"])
    text = rng.choice(words["templates"]).format(noun=rng.choice(words["nouns"]),
                                                day=rng.choice(words["days"]),
                                                place=rng.choice(words["places"]))
    for phrase in words["phrases"]:
        if rng.random() < phrase["rate"] / .85:
            return text + " Next: " + phrase["text"] + "."
    return text


def position(workspace, conversation):
    path = f"workspaces/{workspace}/conversations/{conversation.id}/messages?limit=1"
    items = conversation.users[0].call(path)["items"]
    if not items:
        return 0
    last = items[0]
    line = last["seq"] - int(conversation.key.startswith("group-"))
    if not line and last["kind"] == "SYSTEM":
        return 0
    if not 1 <= line <= conversation.lines or last.get("clientMessageId") != message_id(workspace, conversation, line):
        raise SeedError("Unexpected conversation history.")
    return line


def send_conversation(workspace, conversation, words, bucket):
    path = f"workspaces/{workspace}/conversations/{conversation.id}/messages"
    for line in range(position(workspace, conversation) + 1, conversation.lines + 1):
        key = message_id(workspace, conversation, line)
        sender = conversation.users[(line - 1) % len(conversation.users)]
        payload = dict(clientMessageId=key, text=message(words, key))
        bucket.take()
        sender.call(path, "POST", payload)
    return position(workspace, conversation)


def send(workspace, conversations, words):
    bucket = TokenBucket(RATE)
    with ThreadPoolExecutor(8) as pool:
        jobs = [pool.submit(send_conversation, workspace, c, words, bucket) for c in conversations]
        try:
            total = sum(job.result() for job in as_completed(jobs))
        except Exception:
            for job in jobs:
                job.cancel()
            raise
    report("Messages", bucket.sent)
    if bucket.sent:
        watch_listeners(bucket)
    if total != GROUP_MESSAGES + DIRECT_MESSAGES:
        raise SeedError("Incomplete history.")
    return total


def wait_until_indexed(workspace, total):
    path = "/comms-messages/_count?routing=" + workspace
    body = {"query": {"term": {"workspace_id": workspace}}}
    deadline = time.monotonic() + 600
    while True:
        count = checked(request(SEARCH, path, data=body), "Index count")["count"]
        if metric("outstanding.age") == 0 and count == total:
            print(f"Search Load: {count} messages indexed", flush=True)
            return
        if time.monotonic() > deadline:
            raise SeedError(f"Expected {total} indexed messages, found {count}.")
        time.sleep(2)


def main():
    require_loopback(API, KEYCLOAK, MAILPIT, MANAGEMENT, SEARCH)
    if not math.isfinite(RATE) or RATE <= 0:
        raise SeedError("SEED_RATE must be positive.")
    words = json.loads((ROOT / "load" / "search-words.json").read_text(encoding="utf-8"))
    owner = Account("olivia@acme.test")
    org = ensure_org(owner, "Search Load", "search-load")
    people = ensure_keycloak_accounts(words)
    workspace = next(row["workspaceId"] for row in owner.call("me/workspaces")
                     if row["orgId"] == org and row["slug"] == "search-load")
    rows = ensure_members(owner, org, workspace, people)
    ensure_names(workspace, people, rows)
    groups = ensure_groups(workspace, people)
    dms = ensure_dms(workspace, people)
    total = send(workspace, groups + dms, words)
    wait_until_indexed(workspace, total)


if __name__ == "__main__":
    try:
        main()
    except SeedError as error:
        sys.exit(str(error))
    except Exception as error:
        sys.exit(f"Large seed failed ({type(error).__name__}). Check the local services and retry.")
