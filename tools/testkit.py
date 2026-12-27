#!/usr/bin/env python3
"""Runs the in-game test engine against real modpacks, headless, one environment after another.

    ./gradlew jarJar testkitJar
    tools/testkit.py --pack "<profile>" --env plain --env stage
    tools/testkit.py --pack "<profile>" --env full --only frame,capture
    tools/testkit.py --list

A pack is a Modrinth app profile name or any folder containing mods/. Its jars are only
linked to; the game runs in a scratch folder, so no world, config or option of yours is touched.
"""
import argparse
import json
import os
import pathlib
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time

ROOT = pathlib.Path(__file__).resolve().parent.parent
MODRINTH = pathlib.Path(os.environ.get("MODRINTH_DIR", "~/.local/share/ModrinthApp")).expanduser()

# Libraries the stage mods need; harmless when a pack does not have them.
LIBS = ["architectury", "kotlinforforge", "Theatrical-forge"]
STAGE = LIBS + ["concertstage", "csc-forge", "TheatricalExtraLights", "stagetents", "rackworks", "StagePower"]

# name -> (mod jar name prefixes taken from the pack, what is special about it)
ENVIRONMENTS = {
    "plain": ([], "nothing but this mod"),
    "theatrical": (LIBS, "Theatrical alone"),
    "concertstage": (["architectury", "concertstage", "csc-forge"], "Concert Stage alone, vanilla renderer"),
    "stage": (STAGE, "every stage mod, vanilla renderer"),
    "embeddium": (["embeddium"], "Embeddium replaces the chunk renderer"),
    "stage-embeddium": (STAGE + ["embeddium", "entityculling", "ImmediatelyFast", "ok_zoomer"],
                        "stage mods, render optimisers and a zoom mod"),
    "littletiles": (["LittleTiles", "CreativeCore"], "LittleTiles, vanilla renderer"),
    "littletiles-embeddium": (["LittleTiles", "CreativeCore", "embeddium"], "LittleTiles with Embeddium"),
    "shaders": (["embeddium", "oculus"], "a shader pack under Oculus (needs --shaders)"),
    "shimmer": (STAGE + ["Shimmer"], "stage mods with Shimmer's bloom"),
    "full": (None, "the whole pack"),
}


def java(pack_java):
    if pack_java:
        return pack_java
    found = sorted(MODRINTH.glob("meta/java_versions/zulu17*/bin/java"))
    return str(found[-1]) if found else "java"


def allowed(library):
    verdict = not library.get("rules")
    for rule in library.get("rules", []):
        wanted = rule.get("os", {}).get("name")
        if wanted in (None, "linux"):
            verdict = rule["action"] == "allow"
    return verdict


def command(args, game_dir, size):
    versions = sorted((MODRINTH / "meta/versions").glob(f"{args.minecraft}-*"),
                      key=lambda p: [int(x) for x in re.findall(r"\d+", p.name)])
    if not versions:
        sys.exit(f"no Forge install for {args.minecraft} under {MODRINTH}; launch it once in the Modrinth app")
    version = versions[-1].name
    meta = json.loads((versions[-1] / f"{version}.json").read_text())
    libraries = MODRINTH / "meta/libraries"
    classpath, seen = [], set()
    for library in meta["libraries"]:
        if not allowed(library) or not library.get("include_in_classpath", True):
            continue
        group, artifact, ver, *rest = library["name"].split("@")[0].split(":")
        path = library.get("downloads", {}).get("artifact", {}).get("path") or "/".join(
            [group.replace(".", "/"), artifact, ver, "-".join([artifact, ver, *rest]) + ".jar"])
        if path not in seen and (libraries / path).exists():
            seen.add(path)
            classpath.append(str(libraries / path))
    classpath.append(str(versions[-1] / f"{version}.jar"))
    values = {
        "natives_directory": str(MODRINTH / "meta/natives" / version), "launcher_name": "testkit",
        "launcher_version": "1", "classpath": os.pathsep.join(classpath), "classpath_separator": os.pathsep,
        "library_directory": str(libraries), "version_name": version, "auth_player_name": "Testkit",
        "game_directory": str(game_dir), "assets_root": str(MODRINTH / "meta/assets"),
        "assets_index_name": meta["assetIndex"]["id"], "auth_uuid": "0" * 32, "auth_access_token": "0",
        "clientid": "0", "auth_xuid": "0", "user_type": "legacy", "version_type": "release",
    }

    def expand(items):
        out = []
        for item in items:
            if isinstance(item, dict):
                rules = item.get("rules", [])
                if any("features" in r for r in rules) or not allowed(item):
                    continue
                item = item["value"]
            for text in [item] if isinstance(item, str) else item:
                out.append(re.sub(r"\$\{(\w+)\}", lambda m: values.get(m.group(1), ""), text))
        return out

    jvm = expand(meta["arguments"].get("jvm", []))
    if "-cp" not in jvm:
        jvm += ["-cp", values["classpath"]]
    props = [f"-Xmx{args.memory}", "-Dndidisplays.testkit=true", f"-Dndidisplays.testkit.seed={args.seed}",
             f"-Dndidisplays.testkit.rounds={args.rounds}", *args.jvm]
    if args.only:
        props.append(f"-Dndidisplays.testkit.only={args.only}")
    props.append("-Dndidisplays.relaySelfFeed=true")  # one client is both ends in net.relay
    width, height = size
    return [java(args.java), *props, *jvm, meta["mainClass"], *expand(meta["arguments"]["game"]),
            "--width", str(width), "--height", str(height)]


def headless(cmd, socket, size):
    """Wraps a command in an invisible compositor with a real GPU, on a private session bus."""
    if shutil.which("xvfb-run"):
        return ["xvfb-run", "-a", "-s", f"-screen 0 {size[0]}x{size[1]}x24", *cmd]
    if shutil.which("kwin_wayland"):
        return ["dbus-run-session", "--", "kwin_wayland", "--virtual", "--xwayland", "--no-lockscreen",
                "--no-global-shortcuts", "--width", str(size[0]), "--height", str(size[1]),
                "--socket", socket, "--exit-with-session", str(session_script(cmd))]
    sys.exit("needs xvfb-run or kwin_wayland (or pass --show to use your own screen)")


def session_script(cmd):
    """kwin splits its session command on spaces, so hand it one file instead of a long line."""
    handle, name = tempfile.mkstemp(prefix="testkit-", suffix=".sh")
    os.close(handle)
    path = pathlib.Path(name)
    path.write_text("#!/bin/sh\nunset WAYLAND_DISPLAY\nexec " + " ".join(
        "'" + c.replace("'", "'\\''") + "'" for c in cmd) + "\n")
    path.chmod(0o755)
    return path


def jar(classifier):
    found = sorted((ROOT / "build/libs").glob(f"*-{classifier}.jar"), key=lambda p: p.stat().st_mtime)
    if not found:
        sys.exit(f"no {classifier} jar in build/libs; run ./gradlew jarJar testkitJar first")
    return found[-1]


def run(args, name):
    prefixes, about = ENVIRONMENTS[name]
    out = pathlib.Path(args.out).resolve() / name
    shutil.rmtree(out, ignore_errors=True)
    out.parent.mkdir(parents=True, exist_ok=True)
    (out / "mods").mkdir(parents=True)
    used = []
    if args.pack:
        pack = pathlib.Path(args.pack).expanduser()
        if not pack.is_dir():
            pack = MODRINTH / "profiles" / args.pack
        for mod in sorted((pack / "mods").glob("*.jar")):
            if mod.name.startswith("ndidisplays"):
                continue
            if prefixes is None or any(mod.name.lower().startswith(p.lower()) for p in prefixes):
                if any(mod.name.lower().startswith(x.lower()) for x in args.without):
                    continue
                (out / "mods" / mod.name).symlink_to(mod)
                used.append(mod.name)
    if prefixes and not used:
        print(f"== {name}: skipped, the pack has none of its mods")
        return None
    for source in (pathlib.Path(args.jar) if args.jar else jar("all"), jar("testkit")):
        shutil.copy(source, out / "mods" / source.name)
    (out / "options.txt").write_text("onboardAccessibility:false\nskipMultiplayerWarning:true\n"
                                     "soundCategory_master:0.0\ntutorialStep:none\nenableVsync:false\nmaxFps:120\n")
    if args.shaders:
        pack = pathlib.Path(args.shaders).expanduser().resolve()
        (out / "shaderpacks").mkdir()
        if pack.is_dir():  # Oculus takes no links
            shutil.copytree(pack, out / "shaderpacks" / pack.name)
        else:
            shutil.copy(pack, out / "shaderpacks")
        options = pack.with_name(pack.name + ".txt")  # where Oculus keeps a pack's settings
        if options.exists():
            shutil.copy(options, out / "shaderpacks")
        (out / "config").mkdir()
        (out / "config/oculus.properties").write_text(f"enableShaders=true\nshaderPack={pack.name}\n")
    size = tuple(int(v) for v in args.size.split("x"))
    cmd = command(args, out, size)
    env = dict(os.environ)
    if args.ndi:
        env["NDI_RUNTIME_DIR_V5"] = env["NDI_RUNTIME_DIR_V6"] = args.ndi
        env["LD_LIBRARY_PATH"] = args.ndi
    else:
        env.pop("NDI_RUNTIME_DIR_V5", None)
        env.pop("NDI_RUNTIME_DIR_V6", None)
    # Its own NDI group, on this machine only: real sources stay out of the test and test sources
    # stay out of everyone else's source list.
    ndi = out / "ndi"
    ndi.mkdir(exist_ok=True)
    (ndi / "ndi-config.v1.json").write_text(json.dumps({"ndi": {
        "groups": {"send": "testkit", "recv": "testkit"}, "networks": {"ips": "127.0.0.1"}}}))
    env["NDI_CONFIG_DIR"] = str(ndi)
    if not args.show:
        cmd = headless(cmd, f"testkit-{os.getpid()}", size)
    print(f"== {name}: {about} ({len(used)} mods)", flush=True)
    started = time.time()
    with open(out / "console.log", "w") as log:
        process = subprocess.Popen(cmd, cwd=out, env=env, stdout=log, stderr=log, start_new_session=True)
        try:
            process.wait(args.timeout)
        except (subprocess.TimeoutExpired, KeyboardInterrupt):
            os.killpg(process.pid, signal.SIGKILL)
            process.wait()
    return verdict(name, out, time.time() - started)


def verdict(name, out, seconds):
    report = out / "testkit/report.json"
    crashes = sorted((out / "crash-reports").glob("*.txt")) + sorted(out.glob("hs_err_pid*.log"))
    data = json.loads(report.read_text()) if report.exists() else {"complete": False, "scenarios": []}
    counts = {}
    for scenario in data["scenarios"]:
        status = "CRASH" if scenario["status"] == "RUNNING" else scenario["status"]
        scenario["status"] = status
        counts[status] = counts.get(status, 0) + 1
        if status != "PASS":
            print(f"   {status:5} {scenario['name']}")
            for line in scenario["details"].splitlines()[:12]:
                print(f"         {line[:400]}")
    for crash in crashes:
        text = crash.read_text(errors="replace")
        match = re.search(r"Description: .*\n\n(?:.*\n){1,8}", text)
        print(f"   crash report {crash}\n      " + (match.group(0).strip().replace("\n", "\n      ")[:1200] if match else ""))
    if not data["scenarios"]:
        tail = (out / "console.log").read_text(errors="replace").splitlines()[-12:]
        print("   the game never reached the tests:\n      " + "\n      ".join(line[:300] for line in tail))
    ok = data["complete"] and not crashes and not counts.get("FAIL") and not counts.get("CRASH")
    print(f"   {'OK' if ok else 'FAILED'} in {seconds:.0f}s: "
          + (", ".join(f"{v} {k.lower()}" for k, v in sorted(counts.items())) or "no scenarios"), flush=True)
    return ok


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--pack", help="Modrinth profile name, or a folder containing mods/")
    p.add_argument("--env", action="append", choices=list(ENVIRONMENTS), help="repeatable; default: all")
    p.add_argument("--only", help="comma-separated scenario name prefixes")
    p.add_argument("--without", action="append", default=[], help="leave out pack jars starting with this")
    p.add_argument("--jar", help="test this ndidisplays jar instead of the one in build/libs")
    p.add_argument("--shaders", help="shader pack, zip or folder, to switch on (the pack needs Oculus)")
    p.add_argument("--ndi", help="folder holding the NDI runtime, when it is not installed where the mod finds it")
    p.add_argument("--seed", type=int, default=20261212)
    p.add_argument("--rounds", type=int, default=1, help="fuzz intensity")
    p.add_argument("--size", default="1280x720")
    p.add_argument("--memory", default="6G")
    p.add_argument("--minecraft", default="1.20.1")
    p.add_argument("--java")
    p.add_argument("--jvm", action="append", default=[], help="extra JVM argument, e.g. --jvm=-Dndidisplays.debugCapture=true")
    p.add_argument("--timeout", type=int, default=1800, help="seconds per environment")
    p.add_argument("--out", default=str(ROOT / "run-testkit"))
    p.add_argument("--show", action="store_true", help="run on your own screen instead of headless")
    p.add_argument("--list", action="store_true")
    args = p.parse_args()
    if args.list:
        for name, (_, about) in ENVIRONMENTS.items():
            print(f"{name:16} {about}")
        return
    names = args.env or (list(ENVIRONMENTS) if args.pack else ["plain"])
    results = [run(args, name) for name in names]
    sys.exit(0 if all(r is not False for r in results) else 1)


if __name__ == "__main__":
    main()
