#!/usr/bin/env python3
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])

# 1) Разрешение SYSTEM_ALERT_WINDOW в AndroidManifest.xml
manifest_path = root / "AndroidManifest.xml"
if manifest_path.exists():
    mtext = manifest_path.read_text(encoding="utf-8")
    if "android.permission.SYSTEM_ALERT_WINDOW" not in mtext:
        idx = mtext.find("<application")
        if idx != -1:
            perm = '    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW"/>\n'
            mtext = mtext[:idx] + perm + mtext[idx:]
            manifest_path.write_text(mtext, encoding="utf-8")
            print("Patched AndroidManifest.xml with SYSTEM_ALERT_WINDOW")
        else:
            print("WARNING: <application not found in AndroidManifest.xml", file=sys.stderr)

# 2) Инъекция вызова OmegaOverlay.install(...) в RobloxApplication
candidates = list(root.glob("smali*/com/roblox/client/RobloxApplication.smali"))
if not candidates:
    raise SystemExit("RobloxApplication.smali not found in smali* dirs")

path = candidates[0]
text = path.read_text(encoding="utf-8")

def inject_after_super(src: str, method_regex: str, needle_parts, call_line: str):
    m = re.search(method_regex, src, re.M)
    if not m:
        return src, False
    start = m.start()
    end = src.find(".end method", start)
    if end == -1:
        return src, False
    block = src[start:end]
    lines = block.splitlines(True)
    insert_at = None
    for i, line in enumerate(lines):
        if all(part in line for part in needle_parts):
            insert_at = i + 1
            break
    if insert_at is None:
        for i, line in enumerate(lines):
            if line.strip() == "return-void":
                insert_at = i
                break
    if insert_at is None:
        return src, False
    lines.insert(insert_at, call_line + "\n")
    return src[:start] + "".join(lines) + src[end:], True

text, ok = inject_after_super(
    text,
    r"(?m)^\.method .*attachBaseContext\(Landroid/content/Context;\)V",
    ["invoke-super", "attachBaseContext"],
    "    invoke-static {p1}, Lcom/roblox/client/OmegaOverlay;->install(Landroid/content/Context;)V",
)

if not ok:
    text, ok = inject_after_super(
        text,
        r"(?m)^\.method .*onCreate\(\)V",
        ["invoke-super", "onCreate"],
        "    invoke-static {p0}, Lcom/roblox/client/OmegaOverlay;->install(Landroid/content/Context;)V",
    )

if not ok:
    m = re.search(r"(?m)^\.method static constructor <clinit>\(\)V", text)
    if m:
        start = m.start()
        end = text.find(".end method", start)
        block = text[start:end]
        lines = block.splitlines(True)
        idx = next((i for i, l in enumerate(lines) if l.strip() == "return-void"), None)
        if idx is not None:
            lines.insert(idx, "    invoke-static {}, Lcom/roblox/client/OmegaOverlay;->installFromStatic()V\n")
            text = text[:start] + "".join(lines) + text[end:]
            ok = True

if not ok:
    raise SystemExit("Failed to find injection point in RobloxApplication.smali")

path.write_text(text, encoding="utf-8")
print("Patched:", path)
