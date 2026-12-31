#!/usr/bin/env python3
"""Downloads Termux's Node.js (and the libraries it needs) into the Android project."""
import hashlib, pathlib, re, shutil, subprocess, tempfile, urllib.request

REPO = "https://packages.termux.dev/apt/termux-main"
ROOT = pathlib.Path(__file__).parent / "app" / "src"

def fetch(url):
    with urllib.request.urlopen(url) as r:
        return r.read()

for flavor, arch in (("arm64", "aarch64"), ("x86_64", "x86_64")):
    index = {}
    text = fetch(f"{REPO}/dists/stable/main/binary-{arch}/Packages").decode()
    for block in text.split("\n\n"):
        fields = dict(l.split(": ", 1) for l in block.splitlines() if ": " in l and l[0] != " ")
        if "Package" in fields:
            index[fields["Package"]] = fields

    wanted, queue = set(), ["nodejs-lts"]
    while queue:
        name = queue.pop()
        if name in wanted:
            continue
        wanted.add(name)
        for dep in filter(None, index[name].get("Depends", "").split(",")):
            queue.append(re.split(r"[ (|]", dep.strip())[0])

    abi = "arm64-v8a" if flavor == "arm64" else "x86_64"
    jni = ROOT / flavor / "jniLibs" / abi
    libs = ROOT / flavor / "assets" / "app" / "lib"
    jni.mkdir(parents=True, exist_ok=True)
    libs.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for name in sorted(wanted):
            pkg = index[name]
            print(flavor, name, pkg["Version"])
            data = fetch(f"{REPO}/{pkg['Filename']}")
            assert hashlib.sha256(data).hexdigest() == pkg["SHA256"], name
            deb = pathlib.Path(tmp, name + ".deb")
            deb.write_bytes(data)
            subprocess.run(["dpkg-deb", "-x", deb, f"{tmp}/root"], check=True)
        usr = pathlib.Path(tmp, "root/data/data/com.termux/files/usr")
        shutil.copy(usr / "bin" / "node", jni / "libnode.so")
        # Copy each library under the exact name the binaries ask for.
        queue, done = [jni / "libnode.so"], set()
        while queue:
            dyn = subprocess.run(["readelf", "-d", queue.pop()], check=True, capture_output=True, text=True).stdout
            for name in re.findall(r"NEEDED.*\[(.+)\]", dyn):
                if name not in done and (usr / "lib" / name).exists():
                    done.add(name)
                    shutil.copy(usr / "lib" / name, libs / name)
                    queue.append(libs / name)
