#!/usr/bin/env python3
"""Test previously signed APKs on a fresh disposable Android emulator only."""
import json,pathlib,re,subprocess,sys,time,xml.etree.ElementTree as ET
PKG="com.exmore.app"
OUT=pathlib.Path("upgrade-diagnostic")
OUT.mkdir(exist_ok=True)
summary={"candidateSha256":"6333ee556d531be43f4f0a5d1a39087e107588329b9ae62d5088c65ed5ab347e",
         "upgradeWithoutUninstall":True,"realUserDataTested":False,
         "physicalGoogleLicenseActivationTested":False,"launches":[]}
def redact(text):
    text=re.sub(r"(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}","<email>",text)
    text=re.sub(r"\b[A-Za-z0-9_-]{60,}(?:\.[A-Za-z0-9_-]{40,})*\b","<long-token>",text)
    return text
def adb(*args, timeout=60, check=True):
    p=subprocess.run(["adb",*args],capture_output=True,text=True,timeout=timeout)
    if check and p.returncode: raise RuntimeError(redact((p.stdout+p.stderr)[-1200:]))
    return p.stdout+p.stderr
def sh(*args, **kwargs): return adb("shell",*args,**kwargs)
def info(expected):
    dump=sh("dumpsys","package",PKG)
    code=re.search(r"\bversionCode=(\d+)",dump)
    uid=re.search(r"\buserId=(\d+)",dump) or re.search(r"\bappId=(\d+)",dump)
    data=re.search(r"\bdataDir=(\S+)",dump)
    assert code and int(code.group(1))==expected and uid and data
    return {"versionCode":int(code.group(1)),"uid":int(uid.group(1)),"dataDir":data.group(1)}
def install(path):
    out=adb("install","-r",path,timeout=180)
    assert "Success" in out,redact(out)
def synthetic_notification_permission():
    # This disposable emulator has no user account. Establish an ordinary pre-existing notification grant before startup.
    out=sh("pm","grant",PKG,"android.permission.POST_NOTIFICATIONS",check=False)
    summary.setdefault("syntheticNotificationPermissionSetup",[]).append(redact(out)[-200:])

def state():
    pid=sh("pidof",PKG,check=False).strip()
    if not re.fullmatch(r"\d+(?: \d+)*",pid): pid=""
    activities=sh("dumpsys","activity","activities",check=False)
    focus=sh("dumpsys","window",check=False)
    lines=[x.strip() for x in (activities+"\n"+focus).splitlines() if any(k in x for k in
            ("topResumedActivity","mResumedActivity","mFocusedApp","mCurrentFocus"))]
    return {"pid":pid,"foreground":any(PKG in x for x in lines),"focus":redact("\n".join(lines))[-1500:]}
def logs(label):
    raw=adb("logcat","-d","-v","threadtime",check=False)
    lines=raw.splitlines()
    selected=set()
    for i,line in enumerate(lines):
        if PKG in line or re.search(r"FATAL EXCEPTION|Fatal signal|AndroidRuntime|am_crash|am_proc_died|Force finishing|SystemForegroundService|WorkManager",line):
            selected.update(range(max(0,i-2),min(len(lines),i+10)))
    log=redact("\n".join(lines[i] for i in sorted(selected)))
    crash=redact(adb("logcat","-b","crash","-d","-v","brief",check=False))
    (OUT/(label+".log")).write_text(log[-50000:]+"\n--- crash buffer ---\n"+crash[-20000:])
    return crash
def ui_gate(label):
    try:
        sh("uiautomator","dump","/sdcard/exmore-test.xml",timeout=20)
        root=ET.fromstring(adb("exec-out","cat","/sdcard/exmore-test.xml"))
        texts=[n.get("text","") for n in root.iter("node") if n.get("package")==PKG and n.get("text")]
        relevant=[x for x in texts if any(k in x.lower() for k in ("activate exmore","sign in with google","تفعيل","تسجيل الدخول","license","ترخيص"))]
        result=redact("\n".join(relevant))[:1500]
        (OUT/(label+"-gate.txt")).write_text(result)
        return bool(relevant)
    except Exception as e:
        (OUT/(label+"-gate.txt")).write_text("UI capture unavailable: "+redact(str(e))[:500])
        return False
def launch(label,require_gate=True):
    adb("logcat","-b","all","-c")
    samples=[]
    record={"label":label,"samples":samples}
    summary["launches"].append(record)
    try:
        out=sh("am","start","-W","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-n",PKG+"/.MainActivity",timeout=90,check=False)
        record["amStart"]=redact(out)[-1000:]
        stable=0
        dismissed=False
        for i in range(20):
            s=state()
            samples.append(s)
            if not dismissed and s["pid"] and "GrantPermissionsActivity" in s["focus"]:
                # A system permission prompt is not an app crash; dismiss only this synthetic overlay.
                sh("input","keyevent","KEYCODE_BACK",check=False)
                dismissed=True
                record["systemPermissionOverlayDismissed"]=True
                stable=0
                time.sleep(2)
                continue
            stable=stable+1 if s["pid"] and s["foreground"] else 0
            if stable>=3: break
            time.sleep(2)
        record["stable"]=stable>=3
        # Check that signed-out owner-only license remains a usable foreground screen.
        if stable>=3:
            record["licenseGateVisible"]=ui_gate(label)
            time.sleep(2)
            samples.append(state())
            record["stable"]=bool(samples[-1]["pid"] and samples[-1]["foreground"])
        return record["stable"] and (record.get("licenseGateVisible",False) or not require_gate)
    finally:
        crash=logs(label)
        record["appCrashReported"]=PKG in crash and bool(re.search(r"FATAL EXCEPTION|Fatal signal|AndroidRuntime",crash,re.I))
        print(label+": "+json.dumps({k:v for k,v in record.items() if k!="samples"},ensure_ascii=False),flush=True)
        if record["appCrashReported"]:
            print("App crash evidence: "+crash[-5000:],flush=True)
try:
    install(sys.argv[1])
    synthetic_notification_permission()
    summary["old"]=info(100)
    old_ok=launch("vc100-signed-out",require_gate=False)
    if not old_ok:
        raise RuntimeError("Baseline signed-out start/gate cannot be verified on this emulator")
    sh("am","force-stop",PKG)
    install(sys.argv[2])
    summary["new"]=info(102)
    assert summary["new"]["uid"]==summary["old"]["uid"]
    assert summary["new"]["dataDir"]==summary["old"]["dataDir"]
    ok=launch("vc102-first-upgrade-launch")
    if not ok:
        sh("am","force-stop",PKG)
        second=launch("vc102-second-upgrade-launch")
        summary["secondLaunchRecovered"]=second
        # A fresh install is diagnostic only and happens on this disposable emulator, never on a user's phone.
        if not second:
            adb("uninstall",PKG)
            install(sys.argv[2]); info(102)
            synthetic_notification_permission()
            summary["freshLaunch"]=launch("vc102-fresh-signed-out")
        raise RuntimeError("First upgrade launch was not a stable signed-out license gate; see diagnostics")
    sh("am","force-stop",PKG)
    assert launch("vc102-reopen-with-data"),"Upgrade reopened unsuccessfully"
    summary["status"]="PASS"
    print("PASS: exact signed vc100->vc102 upgrade, app UID/dataDir retained; signed-out gate stable on two launches.")
except Exception as e:
    summary["status"]="FAIL";summary["reason"]=redact(str(e))[:1000]
    raise
finally:
    (OUT/"summary.json").write_text(json.dumps(summary,indent=2,ensure_ascii=False))
