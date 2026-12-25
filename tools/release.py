"""Offline release gate. Reads the tracked snapshot; never signs, uploads or publishes."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
PINNED = {
    "gradle/wrapper/gradle-wrapper.jar": "498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17",
    "app/libs/core-3.5.3.jar": "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82",
}
DENY = re.compile(r"(?i)(?:^|/)(?:\.env(?:\..*)?|local\.properties|keystore\.properties|google-services\.json|id_rsa|id_ed25519|.*\.(?:keystore|p12|jks|pfx|dpapi|key|log|apk|aab|db|sqlite|zip))$")
SECRET = re.compile(rb"-----BEGIN (?:RSA |DSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----|https?://[^\s/<>\x22\x27:@]+:[^\s/<>\x22\x27@]+@|(?:ghp_|github_pat_)[A-Za-z0-9_]{30,}|AKIA[A-Z0-9]{16}")

def require(ok, why):
    if not ok:
        raise SystemExit(why)

def digest(data):
    return hashlib.sha256(data).hexdigest()

def inspect(name, data):
    require(not DENY.search(name), "Private or generated file: "+name)
    require(not SECRET.search(data), "Possible credential: "+name)
    if name.endswith(".jar"):
        require(PINNED.get(name)==digest(data), "Unexpected JAR or checksum: "+name)

def git(*args):
    return subprocess.check_output(["git",*args],cwd=ROOT)

def check_privacy(names):
    manifest="app/src/main/AndroidManifest.xml"
    rules="app/src/main/res/xml/data_extraction_rules.xml"
    require({manifest,rules}.issubset(names),"Missing privacy configuration")
    android="{http://schemas.android.com/apk/res/android}"
    root=ET.parse(ROOT/manifest).getroot()
    allowed={"INTERNET","ACCESS_NETWORK_STATE","MODIFY_AUDIO_SETTINGS","FOREGROUND_SERVICE",
             "FOREGROUND_SERVICE_DATA_SYNC","POST_NOTIFICATIONS","CAMERA"}
    for node in root:
        if node.tag.startswith("uses-permission"):
            require(node.get(android+"name") in {"android.permission."+p for p in allowed},"Review new permission")
    app=root.find("application")
    require(app.get(android+"allowBackup")=="false" and app.get(android+"fullBackupContent")=="false" and
            app.get(android+"dataExtractionRules")=="@xml/data_extraction_rules","Unsafe backup configuration")
    for node in app:
        if node.tag in ("activity","activity-alias","receiver","service","provider"):
            expected="true" if node.tag=="activity" and node.get(android+"name")==".MainActivity" else "false"
            require(node.get(android+"exported")==expected,"Review exported component")
    tree=ET.parse(ROOT/rules).getroot()
    domains={"root","file","database","sharedpref","external","device_root","device_file","device_database","device_sharedpref"}
    for mode in ("cloud-backup","device-transfer"):
        covered={x.get("domain") for x in tree.findall(mode+"/exclude") if x.get("path")=="."}
        require(domains<=covered,"Incomplete backup exclusions: "+mode)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--bundle",action="store_true",help="package unsigned APK and tracked source after a clean build")
    args=parser.parse_args()
    require((ROOT/".git").exists(),"Run in a Git checkout. For a source ZIP, initialize a new local repo and stage reviewed files first.")
    names=sorted(x.decode("utf-8") for x in git("ls-files","-z").split(b"\0") if x)
    for name in names:
        f=ROOT/name
        require(f.is_file() and not f.is_symlink() and f.resolve().is_relative_to(ROOT),"Unexpected path: "+name)
        inspect(name,f.read_bytes())
    for name in [*PINNED,"LICENSE","README.md","app/src/main/assets/THIRD-PARTY-NOTICES.txt","planet.gradle","gradlew"]:
        require(name in names,"Missing: "+name)
    check_privacy(names)
    require("app/src/main/res/drawable/app_icon.png" not in names, "Unused upstream icon may not ship")
    discover=(ROOT/"app/src/main/java/com/wangshaojie/libretv/Discover.java").read_text(encoding="utf-8")
    require("douban.com" not in discover, "Public build only uses user-configured catalog sources")
    for asset in ("default-sources.json","new-sources-1.0.1.json","sg2-preset-keys.json"):
        preset="app/src/main/assets/"+asset
        require(preset in names and json.loads((ROOT/preset).read_text(encoding="utf-8"))==[],
                "Public edition ships no source presets. Verify authorization before changing: "+preset)
    build=(ROOT/"app/build.gradle").read_text(encoding="utf-8")
    version=re.search(r"versionName '(\d+\.\d+\.\d+(?:-rc[1-9]\d*)?)'",build)[1]
    code=re.search(r"versionCode (\d+)",build)[1]
    require(f"## {version}（versionCode {code}）" in (ROOT/"README.md").read_text(encoding="utf-8"),"Release notes mismatch")
    require((ROOT/"LICENSE").read_bytes()==(ROOT/"app/src/main/assets/LICENSE.txt").read_bytes(),"License mismatch")
    print("Checked",len(names),"tracked files; version",version,"code",code)
    if not args.bundle:
        return
    require(not git("status","--porcelain","-uall").strip(),"Commit reviewed changes before packaging.")
    build_dir=ROOT/"app/build"
    lint=ET.parse(build_dir/"reports/lint-results-release.xml")
    require(not any(i.get("severity") in ("Fatal","Error") for i in lint.iter("issue")),"Lint failed")
    tests=[ET.parse(f).getroot() for f in (build_dir/"test-results/testDebugUnitTest").glob("TEST-*.xml")]
    require(tests and any(t.get("name","").endswith("Release170Test") for t in tests),"Run the full suite with -I planet.gradle")
    require(not any(int(t.get(k,"0")) for t in tests for k in ("failures","errors","skipped")),"Review test failures/skips")
    apk=(build_dir/"outputs/apk/release/app-release-unsigned.apk").read_bytes()
    with zipfile.ZipFile(build_dir/"outputs/apk/release/app-release-unsigned.apk") as z:
        require(z.testzip() is None and "AndroidManifest.xml" in z.namelist(),"APK damaged")
        for n in z.namelist():
            if n.startswith("assets/") or DENY.search(n):
                inspect(n,z.read(n))
    dest=ROOT/"dist"/version
    dest.mkdir(parents=True,exist_ok=False)
    source=dest/f"YingXiaoXing-{version}-source.zip"
    with zipfile.ZipFile(source,"w",zipfile.ZIP_DEFLATED) as z:
        for name in names:
            z.write(ROOT/name,name)
    with zipfile.ZipFile(source) as z:
        require(z.testzip() is None and sorted(z.namelist())==names,"Source ZIP mismatch")
    unsigned=dest/f"YingXiaoXing-{version}-unsigned.apk"
    unsigned.write_bytes(apk)
    (dest/"SHA256SUMS").write_text("".join(f"{digest(f.read_bytes())}  {f.name}\n" for f in (source,unsigned)),encoding="utf-8")
    (dest/"REVISION").write_bytes(git("rev-parse","HEAD"))
    print("Local unsigned bundle:",dest)

if __name__=="__main__":
    main()
