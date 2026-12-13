"""Local Minecraft 1.21.1/Fabric smoke launcher. Default: preflight only.

Run with Python isolated mode (-I). Nothing is downloaded. --run is an explicit
launch gate; use it only after the main agent authorizes the smoke test.
Every invocation gets a fresh directory below runtime-test, including gameDir,
mods, natives, temporary files, command metadata, and console/game logs.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MC = Path(r"D:\.minecraft")
VERSION = MC / "versions" / "服务器用整合包1" / "服务器用整合包1.json"
DEFAULT_MOD = ROOT / "build" / "starlight-player-0.4.0+fabric1.21.1.jar"
FALLBACK_JAVA = Path(r"D:\DevEco Studio\jbr\bin\java.exe")


def sha1(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha1").hexdigest()


def allowed(entry: dict) -> bool:
    """Mojang rule order: last matching rule wins; no rules means allow."""
    rules = entry.get("rules")
    if rules is None:
        return True
    result = False
    features = {"has_custom_resolution": True}
    for rule in rules:
        system = rule.get("os", {})
        if system.get("name", "windows") != "windows":
            continue
        if "arch" in system and not re.fullmatch(system["arch"], "amd64"):
            continue
        if "version" in system and not re.search(system["version"], "10.0"):
            continue
        if any(features.get(key, False) != value
               for key, value in rule.get("features", {}).items()):
            continue
        result = rule.get("action") == "allow"
    return result


def library_relative(library: dict) -> str:
    artifact = library.get("downloads", {}).get("artifact", {})
    if artifact.get("path"):
        return artifact["path"]
    coordinate, _, extension = library["name"].partition("@")
    parts = coordinate.split(":")
    group, name, version = parts[:3]
    classifier = "-" + parts[3] if len(parts) > 3 else ""
    return f"{group.replace('.', '/')}/{name}/{version}/{name}-{version}{classifier}.{extension or 'jar'}"


def local_library(relative: str) -> Path:
    directory = (MC / "libraries").resolve()
    target = (directory / relative).resolve()
    if not target.is_relative_to(directory):
        raise ValueError(f"Library path escapes local libraries: {relative}")
    return target


def clean_environment() -> dict:
    environment = os.environ.copy()
    for key in list(environment):
        if key.upper() in {"JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH"}:
            del environment[key]
    return environment


def choose_java(explicit: str | None, working: Path) -> tuple[Path | None, dict, list]:
    candidates = []
    if explicit:
        candidates.append(Path(explicit))
    else:
        appdata = Path(os.environ.get("APPDATA", str(Path.home() / "AppData/Roaming")))
        candidates.append(appdata / ".minecraft/runtime/java-runtime-delta/bin/java.exe")
        for key in ("STARLIGHT_JAVA_HOME", "JAVA_HOME", "JDK_HOME"):
            if os.environ.get(key):
                candidates.append(Path(os.environ[key]) / "bin/java.exe")
        found = shutil.which("java")
        if found:
            candidates.append(Path(found))
        for base in (MC / "runtime", Path(r"D:\Runtimes"), appdata / "PCL",
                     appdata / ".minecraft/runtime", Path.home() / ".jdks",
                     Path(r"C:\Program Files\Java"), Path(r"C:\Program Files\Eclipse Adoptium")):
            if base.is_dir():
                candidates.extend(base.rglob("java.exe"))
        candidates.append(FALLBACK_JAVA)
    seen = set()
    probes = []
    fallback = None
    for candidate in candidates:
        candidate = candidate.resolve()
        key = str(candidate).lower()
        if key in seen or not candidate.is_file():
            continue
        seen.add(key)
        try:
            completed = subprocess.run(
                [str(candidate), "-XshowSettings:properties", "-version"],
                cwd=working, env=clean_environment(), capture_output=True,
                text=True, encoding="utf-8", errors="replace", timeout=20,
            )
            output = completed.stdout + completed.stderr
            version = re.search(r"java\.version\s*=\s*(\S+)", output)
            architecture = re.search(r"os\.arch\s*=\s*(\S+)", output)
            major = int(version[1].split(".")[0]) if version else None
            detail = {"path": str(candidate), "version": version[1] if version else None,
                      "architecture": architecture[1] if architecture else None,
                      "exit_code": completed.returncode}
            probes.append(detail)
            if completed.returncode or not architecture or architecture[1] not in ("amd64", "x86_64"):
                continue
            if major == 21:
                return candidate, detail, probes
            if major == 25 and (candidate == FALLBACK_JAVA.resolve() or explicit):
                fallback = (candidate, detail)
        except (OSError, subprocess.TimeoutExpired) as error:
            probes.append({"path": str(candidate), "error": str(error)})
    if fallback:
        return *fallback, probes
    return None, {}, probes


def expand_arguments(entries: list, substitutions: dict) -> list[str]:
    result = []
    for entry in entries:
        if isinstance(entry, dict):
            if not allowed(entry):
                continue
            entry = entry["value"]
        for value in entry if isinstance(entry, list) else [entry]:
            def replace(match):
                key = match[1]
                if key not in substitutions:
                    raise ValueError(f"Unsupported argument placeholder: {key}")
                return substitutions[key]
            result.append(re.sub(r"\$\{([^}]+)\}", replace, value))
    return result


def validate_mod(path: Path) -> dict:
    with zipfile.ZipFile(path) as archive:
        metadata = json.loads(archive.read("fabric.mod.json"))
        if metadata.get("id") != "starlight_player" or metadata.get("environment") != "client":
            raise ValueError("Expected the built client-only starlight_player mod")
        nested = []
        nested_ids = set()
        for item in metadata.get("jars", []):
            name = item["file"]
            with zipfile.ZipFile(io.BytesIO(archive.read(name))) as dependency:
                info = json.loads(dependency.read("fabric.mod.json"))
                nested_ids.add(info["id"])
                nested.append({"file": name, "id": info["id"], "version": info["version"]})
        builtins = {"java", "minecraft", "fabricloader", "fabric-key-binding-api-v1"}
        missing = set(metadata.get("depends", {})) - builtins - nested_ids
        if missing:
            raise ValueError("Required mod dependencies are not nested: " + ", ".join(sorted(missing)))
        if "starlight_jlayer" not in nested_ids:
            raise ValueError("Built mod is missing its nested JLayer audio dependency")
        return {"id": metadata["id"], "version": metadata["version"], "nested": nested,
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest()}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--run", action="store_true", help="Explicitly launch after a successful preflight")
    mode.add_argument("--prepare", action="store_true", help="Preflight only (the default); never launch")
    parser.add_argument("--mod", default=str(DEFAULT_MOD), help="Built production mod jar")
    parser.add_argument("--java", help="Explicit Java executable; prefer installed Java 21 x64")
    args = parser.parse_args()
    if os.name != "nt":
        parser.error("This launcher targets Windows x64 only")
    if not sys.flags.isolated:
        parser.error("Use Python isolated mode: python -I scripts/runtime-smoke.py")
    runtime = ROOT / "runtime-test"
    runtime.mkdir(exist_ok=True)
    session = Path(tempfile.mkdtemp(prefix="smoke-", dir=runtime)).resolve()
    game = session / "game"
    mods = game / "mods"
    for directory in (mods, session / "tmp", session / "home", session / "logs", session / "native-cache"):
        directory.mkdir(parents=True, exist_ok=True)
    problems = []
    report = {"launch_requested": args.run, "launched": False, "session": str(session),
              "game_directory": str(game), "version_json": str(VERSION), "missing_or_invalid": problems}
    java, java_detail, probes = choose_java(args.java, session)
    report["java"] = java_detail
    report["java_probes"] = probes
    if java is None:
        problems.append("No usable Java 21 x64 or designated JBR Java 25 fallback found")
    elif not java_detail["version"].startswith("21."):
        report["warning"] = "Using Java 25 fallback; Minecraft 1.21.1 normally targets Java 21"

    data = json.loads(VERSION.read_text(encoding="utf-8"))
    if data.get("clientVersion") != "1.21.1" or data.get("mainClass") != "net.fabricmc.loader.impl.launch.knot.KnotClient":
        raise ValueError("Expected the existing Minecraft 1.21.1 Fabric client metadata")
    names = {entry["name"] for entry in data["libraries"]}
    if "net.fabricmc:fabric-loader:0.19.3" not in names:
        raise ValueError("Expected installed Fabric Loader 0.19.3")
    client = VERSION.with_suffix(".jar")
    expected = data["downloads"]["client"]["sha1"]
    if not client.is_file() or sha1(client) != expected:
        problems.append(f"Original vanilla client jar absent or SHA1 differs: {client}")
    else:
        with zipfile.ZipFile(client) as archive:
            if "net/minecraft/client/main/Main.class" not in archive.namelist():
                problems.append("Instance jar does not contain the vanilla client main class")
    report["vanilla_client"] = {"original_path": str(client), "expected_sha1": expected}
    # Java's argument-file decoding can use the Windows legacy code page even
    # when Java reports UTF-8 file.encoding. Keep the verified client on an
    # ASCII path so the original Chinese instance name never enters java.args.
    isolated_client = session / "client.jar"
    if client.is_file() and sha1(client) == expected:
        shutil.copy2(client, isolated_client)
        if sha1(isolated_client) != expected:
            problems.append("Isolated vanilla client copy failed SHA1 verification")
    client = isolated_client
    report["vanilla_client"]["path"] = str(client)

    classpath = []
    natives = []
    skipped = []
    for library in data["libraries"]:
        name = library["name"]
        # Mojang's current metadata allows all three Windows native classifiers
        # with the same OS rule. Explicitly reject ARM64 and 32-bit classifiers.
        if not allowed(library) or any(tag in name for tag in ("natives-windows-arm64", "natives-windows-x86")):
            skipped.append(name)
            continue
        relative = library_relative(library)
        path = local_library(relative)
        artifact = library.get("downloads", {}).get("artifact", {})
        digest = artifact.get("sha1") or library.get("sha1")
        if not path.is_file():
            problems.append(f"Missing local library: {path}")
            continue
        if digest and sha1(path) != digest:
            problems.append(f"Local library SHA1 mismatch: {path}")
            continue
        classpath.append(str(path))
        if ":natives-windows" in name:
            natives.append((path, digest))
    classpath.append(str(client))
    report["classpath"] = classpath
    report["skipped_libraries"] = skipped
    native_dirs = []
    native_files = []
    for archive_path, digest in natives:
        if not digest:
            problems.append(f"Cannot verify official native archive: {archive_path}")
            continue
        # Each archive gets its own new, initially empty extraction directory.
        directory = session / "natives" / archive_path.stem
        directory.mkdir(parents=True)
        native_dirs.append(str(directory))
        with zipfile.ZipFile(archive_path) as archive:
            for item in archive.infolist():
                if not item.filename.lower().endswith(".dll"):
                    continue
                name = Path(item.filename.replace("\\", "/")).name
                payload = archive.read(item)
                if payload[:2] != b"MZ":
                    raise ValueError(f"Native DLL has no PE header: {item.filename}")
                offset = int.from_bytes(payload[60:64], "little")
                if payload[offset:offset + 4] != b"PE\0\0" or payload[offset + 4:offset + 6] != b"\x64\x86":
                    raise ValueError(f"Native DLL is not Windows x64: {item.filename}")
                target = directory / name
                if target.exists():
                    raise ValueError(f"Duplicate native DLL name: {name}")
                target.write_bytes(payload)
                native_files.append(str(target))
    report["native_dlls"] = native_files
    required_dlls = {"lwjgl.dll", "lwjgl_opengl.dll", "lwjgl_stb.dll", "lwjgl_tinyfd.dll",
                     "glfw.dll", "OpenAL.dll", "freetype.dll", "jemalloc.dll"}
    absent_dlls = required_dlls - {Path(name).name for name in native_files}
    if absent_dlls:
        problems.append("Missing Windows x64 native DLLs: " + ", ".join(sorted(absent_dlls)))

    assets = MC / "assets"
    index_id = data["assetIndex"]["id"]
    index_path = assets / "indexes" / f"{index_id}.json"
    report["assets"] = {"directory": str(assets), "index": index_id, "read_only_use": True}
    if not index_path.is_file():
        problems.append(f"Missing existing asset index: {index_path}")
    elif sha1(index_path) != data["assetIndex"]["sha1"]:
        problems.append(f"Asset index SHA1 mismatch: {index_path}")
    else:
        index = json.loads(index_path.read_text(encoding="utf-8"))
        absent = [name for name, entry in index["objects"].items()
                  if not (assets / "objects" / entry["hash"][:2] / entry["hash"]).is_file()]
        report["assets"]["objects"] = len(index["objects"])
        report["assets"]["missing"] = absent
        problems.extend(f"Missing existing asset: {name}" for name in absent)

    mod = Path(args.mod).resolve()
    report["mod_source"] = str(mod)
    if not mod.is_file():
        problems.append(f"Build the production mod jar first: {mod}")
    else:
        try:
            report["mod"] = validate_mod(mod)
            shutil.copy2(mod, mods / mod.name)
        except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
            problems.append(f"Invalid built mod: {error}")

    offline_uuid = uuid.UUID(bytes=hashlib.md5(b"OfflinePlayer:StarlightTest").digest(), version=3).hex
    substitutions = {
        "auth_player_name": "StarlightTest", "version_name": "1.21.1",
        "game_directory": str(game), "assets_root": str(assets), "assets_index_name": index_id,
        "auth_uuid": offline_uuid, "auth_access_token": "0", "clientid": "", "auth_xuid": "",
        "user_type": "legacy", "version_type": "release", "resolution_width": "1280",
        "resolution_height": "800", "natives_directory": os.pathsep.join(native_dirs),
        "launcher_name": "StarlightSmoke", "launcher_version": "1",
        "classpath": os.pathsep.join(classpath),
    }
    jvm = expand_arguments(data["arguments"]["jvm"], substitutions)
    # These are extraction work directories, each requiring a single writable
    # location, unlike java.library.path which accepts a Windows path list.
    for index, argument in enumerate(jvm):
        for property_name in ("jna.tmpdir", "org.lwjgl.system.SharedLibraryExtractPath", "io.netty.native.workdir"):
            if argument.startswith(f"-D{property_name}="):
                jvm[index] = f"-D{property_name}={session / 'native-cache'}"
    game_args = expand_arguments(data["arguments"]["game"], substitutions)
    forbidden = {"--server", "--port", "--quickPlaySingleplayer", "--quickPlayMultiplayer", "--quickPlayRealms"}
    if forbidden.intersection(game_args):
        raise ValueError("Refusing automatic world or server connection arguments")
    extra = ["-Xms512M", "-Xmx3G", "-Dfile.encoding=UTF-8",
             f"-Duser.home={session / 'home'}", f"-Djava.io.tmpdir={session / 'tmp'}",
             f"-Dorg.lwjgl.librarypath={os.pathsep.join(native_dirs)}",
             f"-Dfabric.gameJarPath={client}", f"-Dfabric.modsFolder={mods}",
             f"-XX:ErrorFile={session / 'logs' / 'hs_err_pid%p.log'}"]
    if java and java_detail["version"].startswith("25."):
        extra += ["--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow"]
    command = [str(java) if java else "<missing Java>", *extra, *jvm, data["mainClass"], *game_args]
    # Java argument files avoid Windows' 32K command line limit. UTF-8 matches
    # the installed runtime's default charset. Do not execute a shell command.
    argument_file = session / "java.args"
    argument_file.write_text("\n".join('"' + item.replace("\\", "\\\\").replace('"', '\\"') + '"'
                                       for item in command[1:]) + "\n", encoding="utf-8")
    report["command"] = command
    report["invocation"] = [str(java) if java else "<missing Java>", "@" + str(argument_file)]
    report["ready"] = not problems
    report_path = session / "preflight.json"
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print("Preflight:", report_path)
    print("Java:", java_detail or "not found")
    print("Libraries:", len(classpath) - 1, "Native DLLs:", len(native_files))
    print("Game directory:", game)
    print("Mod:", mod)
    if report.get("warning"):
        print("WARNING:", report["warning"])
    if problems:
        for problem in problems:
            print("BLOCKED:", problem)
        return 2
    if not args.run:
        print("READY. Preflight only; game was not launched. --run is the explicit launch gate.")
        return 0
    # Start at the title screen. No servers.dat, pack config, saves, resource
    # packs, or unrelated mods are read/copied from the original instance.
    (game / "options.txt").write_text("onboardAccessibility:false\ntelemetryOptInExtra:false\nlang:zh_cn\nguiScale:2\npauseOnLostFocus:false\n", encoding="utf-8")
    environment = clean_environment()
    environment["TEMP"] = environment["TMP"] = str(session / "tmp")
    report["launched"] = True
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    console = session / "logs" / "console.log"
    print("Launching isolated client; console log:", console, flush=True)
    with console.open("wb") as output:
        completed = subprocess.run(report["invocation"], cwd=game, env=environment,
                                   stdout=output, stderr=subprocess.STDOUT)
    report["exit_code"] = completed.returncode
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print("Client exit code:", completed.returncode)
    return completed.returncode


if __name__ == "__main__":
    raise SystemExit(main())
