"""P6 only. Keep rotating credentials in one process on the generator."""
import http.client
import json
import os
import re
import secrets
import stat
import threading
import time
import urllib.parse
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


def require(condition):
    if not condition:
        raise ValueError("Invalid staging configuration")


def start(env):
    require(env.get("LOAD_TARGET") == "staging")
    api, issuer = env["LOAD_API"], env["LOAD_ISSUER"]
    org = str(uuid.UUID(env["LOAD_ORG"]))
    origin = r"https://[a-zA-Z0-9.-]+(?::[0-9]+)?"
    require(re.fullmatch(origin, api) and re.fullmatch(origin + "/realms/comms", issuer))
    approval = Path("/etc/comms/load-staging.json")
    info = approval.stat()
    require(info.st_uid == 0 and not info.st_mode & 0o022 and stat.S_ISREG(info.st_mode))
    approved = json.loads(approval.read_text())
    require(approved == dict(target="staging", api=api, issuer=issuer, org=org))
    path = Path(os.environ["LOAD_TOKENS_FILE"]).resolve(strict=True)
    require(not path.is_relative_to(Path.cwd().parent))
    with path.open() as stream:
        info = os.fstat(stream.fileno())
        require(info.st_uid == os.getuid() and stat.S_ISREG(info.st_mode) and not info.st_mode & 0o077)
        grants = json.load(stream)
    require(isinstance(grants, list) and len(grants) == (500 if os.environ.get("SCRIPT") == "search" else 2500))
    for grant in grants:
        require(grant["access_token"] and grant["refresh_token"] and float(grant["expires_at"]) > 0)
    for key in ["access_token", "refresh_token"]:
        require(len({g[key] for g in grants}) == len(grants))
    locks = [threading.Lock() for _ in grants]
    secret = secrets.token_urlsafe(32)
    destination = urllib.parse.urlsplit(issuer)

    def access(i):
        with locks[i]:
            grant = grants[i]
            require(grant is not None)
            if time.time() + 45 >= grant["expires_at"]:
                # An ambiguous refresh failure must never replay a rotating token.
                grants[i] = None
                body = urllib.parse.urlencode(dict(client_id="comms-load", grant_type="refresh_token",
                                                   refresh_token=grant["refresh_token"]))
                connection = http.client.HTTPSConnection(destination.netloc, timeout=5)
                try:
                    connection.request("POST", destination.path + "/protocol/openid-connect/token", body,
                                       {"Content-Type": "application/x-www-form-urlencoded"})
                    response = connection.getresponse()
                    require(response.status == 200)
                    grant = json.load(response)
                    require(grant["access_token"] and grant["refresh_token"] and grant["expires_in"] > 45)
                    grant["expires_at"] = time.time() + grant["expires_in"]
                    grants[i] = grant
                finally:
                    connection.close()
            return grant["access_token"].encode()

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_GET(self):
            try:
                require(secrets.compare_digest(self.headers.get("Authorization", ""), "Bearer " + secret))
                require(re.fullmatch(r"/[0-9]{1,4}", self.path))
                token = access(int(self.path[1:]))
            except Exception:
                self.send_error(503)
                return
            self.send_response(200)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(token)))
            self.end_headers()
            self.wfile.write(token)

    class Server(ThreadingHTTPServer):
        request_queue_size = 128

        def handle_error(self, *args):
            pass

    server = Server(("127.0.0.1", 0), Handler)
    env.update(BROKER="http://127.0.0.1:" + str(server.server_port), BROKER_KEY=secret)
    threading.Thread(target=server.serve_forever, daemon=True).start()
