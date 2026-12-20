#!/usr/bin/env python3
"""Runs a real dedicated server with a crowd of lightweight players on it, in one small Java process.

    tools/testserver.py --eula
    tools/testserver.py --eula --players 30 --classes ../other-checkout

--eula says that you agree to the Minecraft EULA (https://aka.ms/MinecraftEULA), as a server needs.
The players are network connections, not games: no window, no graphics card, about a gigabyte in all.
"""
import argparse
import json
import os
import pathlib
import re
import shutil
import signal
import socket
import subprocess
import sys
import time

from testkit import ROOT, java, verdict


def recipe(args):
    """Lets Gradle say how to start the server, so it need not stay around while the server runs."""
    file = ROOT / "build/test-server.json"
    if not args.no_build:
        subprocess.run([str(ROOT / "gradlew"), "--console=plain", "-q", "runTestServer", f"-PlaunchRecipe={file}"],
                       cwd=ROOT, check=True)
    return json.loads(file.read_text())


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--eula", action="store_true", help="you agree to the Minecraft EULA")
    p.add_argument("--players", type=int, default=10)
    p.add_argument("--memory", default="640M", help="Java heap; the process needs some 400 MB more")
    p.add_argument("--classes", help="test the mod as built in this other checkout, with this one's tests")
    p.add_argument("--no-build", action="store_true", help="start what was built last time")
    p.add_argument("--java")
    p.add_argument("--timeout", type=int, default=420)
    p.add_argument("--out", default=str(ROOT / "run-testserver"))
    args = p.parse_args()
    if not args.eula:
        sys.exit("a server needs you to agree to the Minecraft EULA (https://aka.ms/MinecraftEULA): pass --eula if you do")
    how = recipe(args)
    out = pathlib.Path(args.out).resolve()
    shutil.rmtree(out, ignore_errors=True)
    (out / "config").mkdir(parents=True)
    (out / "eula.txt").write_text("eula=true\n")
    (out / "server.properties").write_text("\n".join([
        "online-mode=false", "server-ip=127.0.0.1", f"server-port={free_port()}", f"max-players={args.players + 2}",
        "level-type=minecraft\\:flat", "generate-structures=false", "spawn-monsters=false", "spawn-animals=false",
        "spawn-npcs=false", "view-distance=4", "simulation-distance=4", "allow-nether=false", "spawn-protection=0",
        "sync-chunk-writes=false", "gamemode=creative", "motd=testkit"]) + "\n")
    # The players bring the video themselves; real NDI sources on the network stay out of it.
    (out / "config/ndidisplays-relay.toml").write_text("[relay]\n\tserverNdi = false\n")
    jvm = [a for a in how["jvm"] if not a.startswith(("-Dtestkit.recipe", "-Dforge.logging", "-Dforge.enableGameTest"))]
    classpath, env = how["classpath"], how["env"]
    if args.classes:
        ours, other = (str(p / "build") for p in (ROOT, pathlib.Path(args.classes).resolve()))
        for kind in ("classes/java/main", "resources/main"):
            classpath = classpath.replace(f"{ours}/{kind}", f"{other}/{kind}")
            env["MOD_CLASSES"] = env["MOD_CLASSES"].replace(f"{ours}/{kind}", f"{other}/{kind}")
    cmd = [args.java or java(None), f"-Xmx{args.memory}", "-Xms128M", "-XX:+UseSerialGC", "-Xss512k",
           "-XX:ReservedCodeCacheSize=96M", "-XX:MaxDirectMemorySize=192M", "-Djava.awt.headless=true",
           f"-Dndidisplays.testkit.players={args.players}", *jvm, "-cp", classpath,
           "cpw.mods.bootstraplauncher.BootstrapLauncher", *how["args"]]
    print(f"== dedicated server, {args.players} players", flush=True)
    started, peak = time.time(), 0
    with open(out / "console.log", "w") as log:
        process = subprocess.Popen(cmd, cwd=out, env={**os.environ, **env}, stdin=subprocess.DEVNULL,
                                   stdout=log, stderr=log, start_new_session=True, preexec_fn=lambda: os.nice(5))
        try:
            while process.poll() is None:
                if time.time() - started > args.timeout:
                    raise TimeoutError
                try:
                    peak = max(peak, int(re.search(r"VmHWM:\s+(\d+)", pathlib.Path(
                        f"/proc/{process.pid}/status").read_text()).group(1)) // 1024)
                except (OSError, AttributeError):
                    pass
                time.sleep(0.5)
        except (TimeoutError, KeyboardInterrupt):
            os.killpg(process.pid, signal.SIGKILL)
            process.wait()
    for line in re.findall(r"\[testkit\] server: (.*)", (out / "console.log").read_text(errors="replace")):
        print("   " + line)
    ok = verdict("server", out, time.time() - started)
    print(f"   at most {peak} MB of memory")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
