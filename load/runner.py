"""Run one generator. Export only aggregate counters and timings."""
import json
import os
import re
import subprocess
import sys
from pathlib import Path


def run():
    profile = os.environ["PROFILE"]
    script = os.environ.get("SCRIPT", "dm")
    if script not in ("dm", "group", "search") or profile not in ("local", "staging"):
        raise ValueError()
    group = script == "group"
    p = json.loads(Path("profiles", (script + "-" if script != "dm" else "") + profile + ".json").read_text())
    if group:
        p["connections"] = sum(p["groups"]) * p.get("repeat", 1) * p["devices"]
    env = {k: os.environ[k] for k in ("PATH", "HOME", "PROFILE", "LOAD_API", "LOAD_TARGET",
           "LOAD_ISSUER", "LOAD_ORG", "DOCKER_HOST") if k in os.environ}
    if profile == "staging":
        from broker import start
        start(env)
    elif profile != "local" or os.getenv("LOAD_TOKENS_FILE"):
        raise ValueError()
    elif (env.get("LOAD_TARGET", "local") != "local"
          or not re.fullmatch(r"http://(localhost|127\.0\.0\.1):[1-9]\d{0,4}", env.get("LOAD_API", "http://localhost:8080"))
          or not re.fullmatch(r"http://(localhost|127\.0\.0\.1):[1-9]\d{0,4}/realms/comms",
                              env.get("LOAD_ISSUER", "http://localhost:8180/realms/comms"))):
        raise ValueError()
    command = sys.argv[1:] + ["run", "--quiet", "--no-usage-report", "--log-output=none", "search.js" if script == "search" else f"realtime-{script}.js"]
    result = subprocess.run(command, env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    metrics = json.loads(result.stdout)
    count = lambda key: metrics[key]["count"]
    if script == "search":
        print(json.dumps(metrics, indent=2))
        if (result.returncode or count("comms_limited") or count("dropped_iterations")
                or not count("comms_common") or count("comms_empty_common") / count("comms_common") >= .01
                or metrics["http_req_failed"]["rate"] >= p["httpFailure"]
                or any(metrics["http_req_duration{name:search-" + route + "}"]["p(95)"] >= p["p95"]
                       for route in ("members", "messages"))):
            raise ValueError()
        return
    expected = count("comms_expected_copies")
    ratio = count("comms_unique_copies") / expected
    failures = count("comms_ws_refused") / count("comms_attempts")
    print(json.dumps(metrics, indent=2))
    print("Expected copies", expected, "comms_delivery_received", ratio, "connection failure rate", failures)
    if group and (metrics["comms_rename_http_ms"]["p(95)"] >= 300
                  or metrics["comms_rename_frame_ms"]["p(95)"] >= 500
                  or count("comms_renames") != p["hold"] // p["changeEvery"]
                  or count("comms_rename_system") != count("comms_expected_renames")
                  or count("comms_rename_updates") != count("comms_expected_renames")
                  or count("comms_closed") != len(p["groups"]) * p.get("repeat", 1)):
        raise ValueError()
    if (result.returncode or not p["receipt"] < ratio <= 1 or failures >= 0.001
            or count("comms_attempts") != p["connections"] or count("comms_ready") != p["connections"]
            or count("comms_held") != p["connections"] or count("comms_sent") != p["hold"] * p["rate"]
            or count("comms_wrong_recipient") or count("comms_limited") or count("dropped_iterations")
            or metrics["comms_delivery_ms"]["p(95)"] >= 500 or metrics["comms_connect_ms"]["p(95)"] >= 1000
            or metrics["ws_connecting"]["p(95)"] >= 1000
            or metrics["http_req_failed"]["rate"] >= p["httpFailure"]):
        raise ValueError()


if __name__ == "__main__":
    try:
        run()
    except Exception:
        sys.exit("Load check failed. Check settings, seed data, samples and thresholds.")
