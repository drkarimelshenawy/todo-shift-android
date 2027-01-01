#!/usr/bin/env python3
"""Signed in-place upgrade on a disposable emulator; no real accounts or license bypass."""
import json, pathlib, re, subprocess, sys, time, tempfile
import xml.etree.ElementTree as ET

PKG = "com.exmore.app"
BASELINE = int(sys.argv[3])
CANDIDATE = int(sys.argv[4]) if len(sys.argv) > 4 else 103
LABEL = sys.argv[5] if len(sys.argv) > 5 else f"vc{BASELINE}"
assert re.fullmatch(r"[A-Za-z0-9-]+", LABEL), "Invalid report label"
TARGET = pathlib.Path("delivery")
TARGET.mkdir(exist_ok=True)
EVIDENCE = TARGET / f"UPGRADE-{LABEL}.json"
DIAG = TARGET / f"diagnostics-{LABEL}"
DIAG.mkdir(exist_ok=True)
TOKEN = f"exmore-upgrade-fixture-vc{BASELINE}"
DATA = f"/data/user/0/{PKG}"
MARKER = f"{DATA}/files/exmore_update_upgrade_fixture.txt"
PREF = f"{DATA}/shared_prefs/todo_shift_v11.xml"
DATE = "2026-11-29"
result = {"baselineVersionCode": BASELINE, "candidateVersionCode": CANDIDATE, "packageName": PKG,
          "installMode": "adb install -r without uninstall or clear",
          "syntheticMarkerRetained": False, "syntheticDatabaseRecordsRetained": False,
          "realUserDataTested": False, "physicalLicensingAcceptanceTested": False}

def adb(*args, timeout=60, check=True):
    p = subprocess.run(["adb", *args], timeout=timeout, text=True, stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT, check=False)
    if check and p.returncode:
        raise RuntimeError(f"adb {args}: {p.returncode}: {p.stdout[-2000:]}")
    return p.stdout

def shell(*args, timeout=60, check=True):
    return adb("shell", *args, timeout=timeout, check=check)

def capture(label):
    for name, args in {
        "logcat": ("logcat", "-b", "all", "-d", "-v", "threadtime"),
        "crash": ("logcat", "-b", "crash", "-d", "-v", "threadtime"),
        "exit-info": ("shell", "dumpsys", "activity", "exit-info", PKG),
        "activities": ("shell", "dumpsys", "activity", "activities"),
        "windows": ("shell", "dumpsys", "window", "windows"),
        "processes": ("shell", "ps", "-A"),
        "package": ("shell", "dumpsys", "package", PKG),
    }.items():
        try:
            out = adb(*args, timeout=30, check=False)
            (DIAG / f"{label}-{name}.txt").write_text(out)
            if name in ("crash", "exit-info"):
                print(f"DIAGNOSTIC {label} {name}:\n{out[-12000:]}", flush=True)
            if name == "logcat":
                relevant = [line for line in out.splitlines() if re.search(r"com\.exmore\.app|FATAL EXCEPTION|AndroidRuntime|ANR in", line)]
                print(f"DIAGNOSTIC {label} logcat:\n" + "\n".join(relevant[-120:]), flush=True)
        except Exception as e:
            print(f"DIAGNOSTIC capture {label}/{name}: {e}", flush=True)

def info(expected):
    dump = shell("dumpsys", "package", PKG)
    code = re.search(r"\bversionCode=(\d+)", dump)
    uid = re.search(r"\buserId=(\d+)", dump) or re.search(r"\bappId=(\d+)", dump)
    data = re.search(r"\bdataDir=(\S+)", dump)
    assert code and int(code.group(1)) == expected, dump
    assert uid and data, "No UID or data directory reported"
    return {"versionCode": int(code.group(1)), "uid": int(uid.group(1)), "dataDir": data.group(1)}

def install(path):
    out = adb("install", "-r", path, timeout=180)
    print(f"INSTALL: {path}: {out.strip()}", flush=True)
    assert "Success" in out, out

def app_crash(log):
    return bool(re.search(r"FATAL EXCEPTION[^\n]*\n(?:(?!FATAL EXCEPTION)[^\n]*\n){0,8}[^\n]*Process: com\.exmore\.app(?:,|\s|$)", log)
                or re.search(r"ANR in com\.exmore\.app(?:\s|$)", log))

def dismiss_runtime_permission(activity):
    # Respond to the actual Android permission prompt, not the app license screen.
    # Denying an optional permission matches a real user choice.
    if not any("GrantPermissionsActivity" in line for line in activity.splitlines()
               if "topResumedActivity" in line or "mResumedActivity" in line):
        return False
    if PKG + "/" not in activity:
        return False
    shell("uiautomator", "dump", "/sdcard/exmore-permission.xml", timeout=30)
    xml = ET.fromstring(shell("cat", "/sdcard/exmore-permission.xml"))
    for node in xml.iter("node"):
        rid = node.get("resource-id", "")
        if not re.fullmatch(r"(?:com\.google\.android|com\.android)\.permissioncontroller:id/permission_deny_button", rid):
            continue
        if node.get("enabled") != "true":
            continue
        bounds = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
        if len(bounds) == 4:
            x1, y1, x2, y2 = bounds
            shell("input", "tap", str((x1+x2)//2), str((y1+y2)//2))
            print("Responded to Android runtime permission dialog: deny", flush=True)
            return True
    return False

def launch(label):
    # A real launcher intent, then observe the same process in the foreground.
    # Never relaunch a crashed app just to turn the check green.
    adb("logcat", "-b", "all", "-c")
    out = shell("am", "start", "-W", "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LAUNCHER", "-n", PKG + "/.MainActivity", timeout=90)
    (DIAG / f"{label}-am-start.txt").write_text(out)
    print(f"LAUNCH {label}: {out}", flush=True)
    assert "Status: ok" in out, out
    deadline = time.monotonic() + 120
    stable_since = None
    last_pid = None
    while time.monotonic() < deadline:
        crash = adb("logcat", "-b", "crash", "-d", "-v", "threadtime")
        assert not app_crash(crash), f"{label}: app crash detected"
        pid = shell("pidof", PKG, check=False).strip()
        pid = pid if re.fullmatch(r"\d+(?: \d+)*", pid) else ""
        activity = shell("dumpsys", "activity", "activities")
        foreground = any(PKG + "/" in line for line in activity.splitlines()
                         if "topResumedActivity" in line or "mResumedActivity" in line)
        if last_pid and pid != last_pid:
            raise AssertionError(f"{label}: application process disappeared or restarted ({last_pid} -> {pid})")
        if pid:
            last_pid = pid
        if pid and not foreground and dismiss_runtime_permission(activity):
            stable_since = None
            time.sleep(2)
            continue
        if pid and foreground:
            if stable_since is None: stable_since = time.monotonic()
            if time.monotonic() - stable_since >= 10:
                full = adb("logcat", "-b", "all", "-d", "-v", "threadtime")
                assert not app_crash(full), f"{label}: crash or ANR"
                capture(label)
                return {"pid": pid, "foregroundStableSeconds": 10, "licenseScreenAllowed": True}
        else:
            stable_since = None
        time.sleep(2)
    raise AssertionError(f"{label}: app never reached a stable foreground process; last PID={last_pid}")

def root():
    # adbd can already be root, or close its transport while restarting for
    # "adb root". Wait for a usable, booted root shell rather than relying on
    # the acknowledgement from that transient connection.
    deadline = time.monotonic() + 90
    last_error = "root shell not ready"
    while time.monotonic() < deadline:
        try:
            adb("wait-for-device", timeout=15)
            uid = shell("id", "-u", timeout=10).strip()
            if uid == "0":
                if shell("getprop", "sys.boot_completed", timeout=10).strip() == "1":
                    return
                last_error = "emulator not boot-completed"
            else:
                adb("root", timeout=15)
                last_error = "waiting for restarted adbd"
        except (RuntimeError, subprocess.TimeoutExpired) as e:
            last_error = str(e)
            print(f"Waiting for emulator root transport: {last_error}", flush=True)
        time.sleep(2)
    raise AssertionError(f"Disposable emulator root unavailable: {last_error}")

def seed(uid):
    # Only synthetic data, never touches Google / license / account preferences.
    # adb root must never leave an app-private directory owned by root.
    # The earlier marker setup created files/ without ensuring its ownership.
    for directory in (f"{DATA}/files", f"{DATA}/shared_prefs"):
        if shell("test", "-d", directory, "&&", "echo", "exists", check=False).strip() != "exists":
            shell("mkdir", "-p", directory)
            shell("chown", f"{uid}:{uid}", directory)
            shell("chmod", "700", directory)
            shell("restorecon", directory)
        ownership = shell("stat", "-c", "%u:%g", directory).strip()
        assert ownership == f"{uid}:{uid}", f"App-private directory ownership mismatch: {directory} {ownership}"
    shell("sh", "-c", f"'printf %s {TOKEN} > {MARKER}'")
    shell("chown", f"{uid}:{uid}", MARKER)
    shell("chmod", "600", MARKER)
    shell("restorecon", MARKER)
    assert shell("cat", MARKER) == TOKEN
    db = {key: [] for key in ("calendars","days","rates","incomeSources","paymentMethods","payments",
        "settlements","monthSnapshots","auditLog","dayItems","tasks","obligations","obligationPayments")}
    db["schemaVersion"] = 13
    db["calendars"] = [{"id":"upgrade-calendar","name":"Synthetic calendar","colorHex":"#123456","visible":True,"order":0,"financial":False}]
    db["days"] = [{"id":"upgrade-day","date":DATE,"calendarId":"upgrade-calendar",
                   "note":"Legacy calendar notice", "segments":[{"id":"upgrade-shift","kind":"OFF","note":"Synthetic shift comment"}]}]
    db["dayItems"] = [{"id":"upgrade-note","date":DATE,"type":"NOTE","title":"Synthetic note",
                         "details":"Keep original note","noteCalendarLinked":False,"createdAt":1,"updatedAt":1}]
    db["tasks"] = [{"id":"upgrade-task","date":DATE,"title":"Synthetic task","details":"Keep original task",
                      "priority":"NORMAL","status":"TODO","repeat":"NONE","createdAt":1,"updatedAt":1}]
    # Keep any existing unrelated keys. A fresh unlicensed baseline may not create this file.
    raw = shell("cat", PREF, check=False)
    prefs = ET.fromstring(raw) if raw.lstrip().startswith("<?xml") or raw.lstrip().startswith("<map") else ET.Element("map")
    for child in list(prefs):
        if child.get("name") in {"database","migrated_from_rc1"}: prefs.remove(child)
    ET.SubElement(prefs, "string", {"name":"database"}).text = json.dumps(db, ensure_ascii=False)
    ET.SubElement(prefs, "boolean", {"name":"migrated_from_rc1","value":"true"})
    with tempfile.TemporaryDirectory() as d:
        p = pathlib.Path(d)/"fixture.xml"
        ET.ElementTree(prefs).write(p, encoding="utf-8", xml_declaration=True)
        adb("push", str(p), PREF)
    shell("chown", f"{uid}:{uid}", PREF)
    shell("chmod", "600", PREF)
    shell("restorecon", PREF)
    assert read_fixture() == db
    return db

def read_fixture():
    prefs = ET.fromstring(shell("cat", PREF))
    return json.loads(prefs.find("./string[@name='database']").text)

def verify_fixture(before):
    after = read_fixture()
    for key in ("calendars","tasks"):
        for row in before[key]:
            found = [item for item in after[key] if item["id"] == row["id"]]
            assert len(found)==1 and all(found[0].get(k)==v for k,v in row.items()), f"Lost/changed {key}: {row['id']}"
    note = before["dayItems"][0]
    found = [item for item in after["dayItems"] if item["id"]==note["id"]]
    assert len(found)==1 and all(found[0].get(k)==v for k,v in note.items()), "Standalone note changed"
    day = after["days"]
    assert len(day)==1 and day[0]["id"]=="upgrade-day" and day[0]["date"]==DATE and day[0]["calendarId"]=="upgrade-calendar"
    shift = day[0]["segments"]
    assert len(shift)==1 and all(shift[0].get(k)==v for k,v in before["days"][0]["segments"][0].items()), "Shift lost/changed"
    if day[0].get("note") == "Legacy calendar notice":
        assert not any(item["type"]=="NOTICE" and item.get("details")=="Legacy calendar notice" for item in after["dayItems"])
    else:
        matches=[item for item in after["dayItems"] if item["type"]=="NOTICE" and item.get("details")=="Legacy calendar notice"]
        assert day[0].get("note","")=="" and len(matches)==1 and matches[0]["date"]==DATE, "Legacy day note lost or duplicated"
    return True

phase = "baseline"
try:
    install(sys.argv[1])
    result["old"] = info(BASELINE)
    result["oldLaunch"] = launch("baseline")
    phase = "seed"
    shell("am", "force-stop", PKG)
    root()
    fixture = seed(result["old"]["uid"])
    phase = "upgrade-install"
    install(sys.argv[2])
    result["new"] = info(CANDIDATE)
    assert result["new"]["uid"] == result["old"]["uid"], "Package UID changed"
    assert result["new"]["dataDir"] == result["old"]["dataDir"], "App data directory changed"
    assert shell("cat", MARKER) == TOKEN, "Synthetic file lost"
    result["syntheticMarkerRetained"] = True
    verify_fixture(fixture)
    phase = "candidate-launch"
    result["newLaunch"] = launch("candidate")
    phase = "post-launch-data"
    assert shell("cat", MARKER) == TOKEN
    result["syntheticDatabaseRecordsRetained"] = verify_fixture(fixture)
    result["status"] = "PASS"
    print(f"PASS: vc{BASELINE} to vc{CANDIDATE}; foreground stable, UID/dataDir, marker and synthetic DB records preserved.", flush=True)
except Exception as e:
    result["status"] = "FAIL"
    result["phase"] = phase
    result["reason"] = str(e)[:2000]
    capture("failure-" + phase)
    raise
finally:
    EVIDENCE.write_text(json.dumps(result,indent=2)+"\n")
