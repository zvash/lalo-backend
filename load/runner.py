"""Run one generator. Export only aggregate counters and timings."""
import json
import os
import re
import subprocess
import sys
from pathlib import Path


def run():
    profile = os.environ["PROFILE"]
    p = json.loads(Path("profiles", profile + ".json").read_text())
    env = {k: os.environ[k] for k in ("PATH", "HOME", "PROFILE", "LOAD_API", "LOAD_TARGET",
           "LOAD_ISSUER", "LOAD_ORG", "DOCKER_HOST") if k in os.environ}
    if profile == "staging":
        from broker import start
        start(env)
    elif profile != "local" or os.getenv("LOAD_TOKENS_FILE"):
        raise ValueError()
    elif (env.get("LOAD_TARGET", "local") != "local"
          or not re.fullmatch(r"http://(localhost|127\.0\.0\.1):[1-9]\d{0,4}", env.get("LOAD_API", "http://localhost:8080"))
          or not re.fullmatch(r"http://(localhost|127\.0\.0\.1):[1-9]\d{0,4}/realms/lalo",
                              env.get("LOAD_ISSUER", "http://localhost:8180/realms/lalo"))):
        raise ValueError()
    command = sys.argv[1:] + ["run", "--quiet", "--no-usage-report", "--log-output=none", "realtime-dm.js"]
    result = subprocess.run(command, env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    metrics = json.loads(result.stdout)
    count = lambda key: metrics[key]["count"]
    expected = p["hold"] * p["rate"] * 2 * p["devices"]
    ratio = count("lalo_unique_copies") / expected
    failures = count("lalo_ws_refused") / count("lalo_attempts")
    print(json.dumps(metrics, indent=2))
    print("Expected copies", expected, "lalo_delivery_received", ratio, "connection failure rate", failures)
    if (result.returncode or not p["receipt"] < ratio <= 1 or failures >= 0.001
            or count("lalo_attempts") != p["connections"] or count("lalo_ready") != p["connections"]
            or count("lalo_held") != p["connections"] or count("lalo_sent") != p["hold"] * p["rate"]
            or count("lalo_wrong_recipient") or count("lalo_limited") or count("dropped_iterations")
            or metrics["lalo_delivery_ms"]["p(95)"] >= 500 or metrics["lalo_connect_ms"]["p(95)"] >= 1000
            or metrics["ws_connecting"]["p(95)"] >= 1000
            or metrics["http_req_failed"]["rate"] >= p["httpFailure"]):
        raise ValueError()


if __name__ == "__main__":
    try:
        run()
    except Exception:
        sys.exit("Load check failed. Check settings, seed data, samples and thresholds.")
