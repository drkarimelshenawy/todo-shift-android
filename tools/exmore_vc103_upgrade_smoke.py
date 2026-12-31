#!/usr/bin/env python3
"""Disposable Android-emulator upgrade smoke. No real user data or licensing bypass."""
import json, pathlib, re, subprocess, sys, time
PKG = "com.exmore.app"
MARKER = "/data/user/0/com.exmore.app/files/exmore_update_upgrade_fixture.txt"
BASELINE = int(sys.argv[3])
CANDIDATE = 103
TOKEN = f"exmore-upgrade-fixture-vc{BASELINE}"
EVIDENCE = pathlib.Path("upgrade-evidence.json")
result = {"baselineVersionCode": BASELINE, "candidateVersionCode": CANDIDATE, "packageName": PKG,
          "installMode": "adb install -r without uninstall or clear",
          "syntheticMarkerRetained": None, "realUserDataTested": False,
          "physicalLicensingAcceptanceTested": False}
def adb(*args, timeout=60):
    return subprocess.check_output(["adb", *args], timeout=timeout, text=True, stderr=subprocess.STDOUT)
def shell(*args, timeout=60):
    return adb("shell", *args, timeout=timeout)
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
    assert "Success" in out, out
def launch():
    adb("logcat", "-c")
    out = shell("am", "start", "-W", "-n", PKG + "/.MainActivity", timeout=90)
    assert "Status: ok" in out, out
    time.sleep(5)
    assert shell("pidof", PKG).strip(), "Startup process not running"
    log = adb("logcat", "-d", "-v", "brief")
    assert not re.search(r"FATAL EXCEPTION[^\n]*\n(?:[^\n]*\n){0,8}[^\n]*Process: com\.exmore\.app", log), "Application crash"
    return "launched; license screen may be expected"
def try_root_fixture(uid):
    try:
        adb("root")
        adb("wait-for-device")
        if "uid=0" not in shell("id"):
            return False
        # Only a synthetic marker under the disposable emulator's private app files.
        shell("mkdir", "-p", "/data/user/0/" + PKG + "/files")
        shell("sh", "-c", "'printf %s " + TOKEN + " > " + MARKER + "'")
        shell("chown", str(uid) + ":" + str(uid), MARKER)
        shell("chmod", "600", MARKER)
        assert shell("cat", MARKER) == TOKEN
        return True
    except Exception as e:
        result["syntheticMarkerSetupUnavailable"] = str(e)[:300]
        return False
try:
    install(sys.argv[1])
    result["old"] = info(BASELINE)
    result["oldLaunch"] = launch()
    shell("am", "force-stop", PKG)
    marker = try_root_fixture(result["old"]["uid"])
    assert marker, "Disposable emulator could not create synthetic app-private fixture"
    install(sys.argv[2])
    result["new"] = info(CANDIDATE)
    assert result["new"]["uid"] == result["old"]["uid"], "Package UID changed"
    assert result["new"]["dataDir"] == result["old"]["dataDir"], "App data directory changed"
    if marker:
        assert shell("cat", MARKER) == TOKEN, "Synthetic app-private file lost"
        result["syntheticMarkerRetained"] = True
    result["newLaunch"] = launch()
    result["status"] = "PASS"
    print(f"PASS: baseline vc{BASELINE} to vc{CANDIDATE} in-place signed upgrade and startup; UID/dataDir and synthetic file unchanged.")
except Exception as e:
    result["status"] = "FAIL"
    result["reason"] = str(e)[:1000]
    raise
finally:
    EVIDENCE.write_text(json.dumps(result,indent=2)+"\n")
