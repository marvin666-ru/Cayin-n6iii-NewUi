#!/usr/bin/env python3
"""Exercise the UI Performance shell scripts against fake sysfs and logcat."""

import contextlib
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time

MODULE = Path(__file__).resolve().parents[2] / "modules/ui-performance"
PACKAGE = ("controls.sh", "service.sh", "uninstall.sh")
OFF = "320000000"
ON = "600000000"


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(str(value) + "\n")


def wait_for(predicate, label):
    end = time.monotonic() + 6
    while time.monotonic() < end:
        if predicate():
            return
        time.sleep(0.03)
    raise AssertionError(label)


def executable(path, script):
    path.write_text(script)
    path.chmod(0o755)


def check(root):
    sysfs = root / "sys"
    proc = root / "proc"
    module = root / "module"
    binaries = root / "bin"
    module.mkdir()
    binaries.mkdir()
    for name in PACKAGE:
        text = (MODULE / name).read_text()
        text = re.sub(r'^([A-Z0-9]+)=/sys/(.*)$',
                      lambda match: match[1] + '="$TEST_ROOT/sys/' + match[2] + '"',
                      text, flags=re.MULTILINE)
        text = text.replace("/proc/sys/kernel/random/boot_id", '"$TEST_ROOT/proc/sys/kernel/random/boot_id"')
        text = text.replace('"/proc/', '"$TEST_ROOT/proc/')
        (module / name).write_text(text)

    cpu = sysfs / "devices/system/cpu/cpufreq"
    cpu0, cpu4 = (cpu / name / "scaling_governor" for name in ("policy0", "policy4"))
    gpu = sysfs / "class/kgsl/kgsl-3d0/devfreq"
    minimum = gpu / "min_freq"
    maximum = gpu / "max_freq"
    backlight = sysfs / "class/backlight/panel0-backlight/bl_power"
    for policy in (cpu0, cpu4):
        write(policy, "ondemand")
        write(policy.with_name("scaling_available_governors"), "performance schedutil powersave ondemand")
    write(gpu / "available_frequencies", f"{OFF} {ON} 950000000")
    write(minimum, OFF)
    write(maximum, "950000000")
    write(backlight, 4)
    write(proc / "sys/kernel/random/boot_id", "current-boot")
    write(module / "original_state", "performance\nperformance\n600000000\nprevious-boot")
    events = root / "incoming"
    os.mkfifo(events)
    log = module / "apply.log"
    logcat_pid = root / "logcat-pid"

    executable(binaries / "getprop", '''#!/bin/sh
case "$1" in
    ro.product.model) echo N6iii ;;
    ro.build.version.release) echo 12 ;;
    sys.boot_completed) echo 1 ;;
esac
''')
    executable(binaries / "flock", f"""#!{sys.executable}
import fcntl, sys
try:
    fcntl.flock(int(sys.argv[-1]), fcntl.LOCK_EX | fcntl.LOCK_NB)
except BlockingIOError:
    sys.exit(1)
""")
    executable(binaries / "logcat", f"""#!{sys.executable}
import os
from pathlib import Path
Path({str(logcat_pid)!r}).write_text(str(os.getpid()))
with open({str(events)!r}) as source:
    for event in source:
        print(event.strip(), flush=True)
""")
    env = {**os.environ, "PATH": f"{binaries}:{os.environ['PATH']}", "TEST_ROOT": str(root)}
    zsh = shutil.which("zsh")
    shell = [zsh, "--emulate", "sh"] if zsh else [shutil.which("bash")]
    args = [*shell, str(module / "service.sh")]
    with (root / "worker-output").open("w") as output, contextlib.ExitStack() as cleanup:
        service = subprocess.Popen(args, env=env, stdout=output, stderr=output)

        def stop_service():
            if service.poll() is None:
                service.terminate()
                service.wait(timeout=6)

        cleanup.callback(stop_service)
        fd = None

        def connect_logcat():
            nonlocal fd
            try:
                fd = os.open(events, os.O_WRONLY | os.O_NONBLOCK)
            except OSError:
                return False
            return True

        def close_events():
            if fd is not None:
                os.close(fd)

        cleanup.callback(close_events)
        wait_for(connect_logcat, "logcat did not start")
        worker_args = proc / str(service.pid) / "cmdline"
        worker_args.parent.mkdir(parents=True)
        worker_args.write_bytes(b"\0".join(arg.encode() for arg in args) + b"\0")

        assert cpu0.read_text().strip() == cpu4.read_text().strip() == "schedutil"
        assert (module / "original_state").read_text().splitlines() == ["ondemand", "ondemand", OFF, "current-boot"]
        subprocess.run(args, env=env, timeout=2, check=True)
        assert (module / ".worker").read_text().strip() == str(service.pid)

        os.write(fd, b"1\n")
        time.sleep(0.2)
        assert minimum.read_text().strip() == OFF
        write(backlight, 0)
        wait_for(lambda: minimum.read_text().strip() == ON, "GPU floor did not rise after backlight settled")
        wait_for(lambda: "screen=on" in log.read_text(), "screen-on state not logged")
        assert cpu0.read_text().strip() == cpu4.read_text().strip() == "performance"
        last_log = log.stat().st_mtime_ns
        os.write(fd, b"1\n1\n")
        time.sleep(0.35)
        assert log.stat().st_mtime_ns == last_log, "duplicates rewrote the state log"

        write(backlight, 4)
        os.write(fd, b"1\n0\n")
        wait_for(lambda: minimum.read_text().strip() == OFF, "rapid screen-off event was lost")
        assert cpu0.read_text().strip() == cpu4.read_text().strip() == "schedutil"
        write(maximum, "430000000")
        write(backlight, 0)
        os.write(fd, b"1\n")
        wait_for(lambda: "screen=on" in log.read_text() and "gpu_max=430000000" in log.read_text(),
                 "lower ceiling was not observed")
        assert minimum.read_text().strip() == OFF, "GPU floor exceeded the active ceiling"

        previous_listener = int(logcat_pid.read_text())
        os.kill(previous_listener, signal.SIGTERM)
        os.close(fd)
        fd = None
        wait_for(connect_logcat, "logcat did not reconnect")
        wait_for(lambda: logcat_pid.read_text().isdigit() and int(logcat_pid.read_text()) != previous_listener,
                 "logcat PID did not change")
        write(maximum, "950000000")
        os.write(fd, b"1\n")
        wait_for(lambda: minimum.read_text().strip() == ON, "GPU floor did not recover")
        write(cpu4, "powersave")
        listener = int(logcat_pid.read_text())
        subprocess.run([*shell, str(module / "uninstall.sh")], env=env, check=True, timeout=6)
        assert service.wait(timeout=3) == 0
        assert cpu0.read_text().strip() == "ondemand"
        assert cpu4.read_text().strip() == "powersave"
        assert minimum.read_text().strip() == OFF
        assert maximum.read_text().strip() == "950000000"
        assert not (module / ".screen-events").exists() and not (module / ".worker").exists()
        try:
            os.kill(listener, 0)
        except ProcessLookupError:
            pass
        else:
            raise AssertionError("logcat survived uninstall")


if __name__ == "__main__":
    build = MODULE / "build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="host-test-", dir=build) as temp:
        try:
            check(Path(temp))
        except Exception:
            output = Path(temp) / "worker-output"
            if output.exists():
                print(output.read_text(), file=sys.stderr, end="")
            raise
    print("PASS: new boot snapshot, single worker, event settling, duplicate events, display ceiling, logcat reconnect and uninstall rollback")
