"""Repeat one real route at two heap limits, comparing saves after menu loads."""
import os
from pathlib import Path
import subprocess
import sys

field = Path(__file__).with_name("field.py")
seed = int(os.environ.get("PB_SEED", 9900))


def run(heap):
    env = os.environ.copy()
    env.pop("PB_PREVIOUS_DIR", None)
    env.update(PB_SEED=str(seed), PB_HEAP_MB=str(heap), PB_COMPARE_SAVES="true",
               PB_DISK_RMS="true" if heap == 32 else "false")
    result = subprocess.run([sys.executable, field, sys.argv[1], "--natural", "--bb9900"],
                            text=True, env=env, stdout=subprocess.PIPE, timeout=2450)
    if result.returncode:
        print(result.stdout)
        result.check_returncode()
    lines = result.stdout.splitlines()
    slots = [line.split() for line in lines if line.startswith("SLOT ")]
    if len(slots) != 20 or any(int(i) != n or len(digest) != 64
                               for n, (_, i, digest) in enumerate(slots, 1)):
        raise AssertionError("missing chapter saves")
    summary, = [line for line in lines if line.startswith("PASS natural ")]
    print(f"{heap} MiB {summary}", flush=True)
    return slots, summary.split(" p95_us=")[0]


if __name__ == "__main__":
    small, route = run(32)
    standard, reference = run(48)
    for i, (left, right) in enumerate(zip(small, standard), 1):
        if left != right:
            raise AssertionError(f"save bytes or restored state diverged at checkpoint {i}")
    if route != reference:
        raise AssertionError("campaign counters changed")
    print(f"PASS seed {seed}, 20 primary saves and restored states identical, matching ending and counters")
