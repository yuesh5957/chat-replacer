#!/usr/bin/env python3
"""把 ChatReplacer 模块自动集成进 fcitx5-android 源码。"""
from pathlib import Path
import re
import sys

ROOT = Path.cwd()
HOST = ROOT / "fcitx5-android"
APP = HOST / "app" / "src" / "main"
OLD_PKG = "com.example.chatreplacer.replacer"
PKG = "org.fcitx.fcitx5.android.replacer"
DST = APP / "java" / "org" / "fcitx" / "fcitx5" / "android" / "replacer"


def copy_module():
    src = ROOT / "replacer"
    files = sorted(src.glob("*.kt"))
    if not files:
        sys.exit("ERROR: 找不到 replacer/*.kt")
    DST.mkdir(parents=True, exist_ok=True)
    for f in files:
        text = f.read_text(encoding="utf-8").replace(OLD_PKG, PKG)
        (DST / f.name).write_text(text, encoding="utf-8")
        print(f"[copy] {f.name}")


def copy_resources():
    src = ROOT / "accessibility_service_config.xml"
    if not src.exists():
        sys.exit("ERROR: 找不到 accessibility_service_config.xml")
    res_xml = APP / "res" / "xml"
    res_xml.mkdir(parents=True, exist_ok=True)
    (res_xml / "accessibility_service_config.xml").write_text(
        src.read_text(encoding="utf-8"), encoding="utf-8"
    )
    print("[copy] res/xml/accessibility_service_config.xml")


def merge_strings():
    target = APP / "res" / "values" / "strings.xml"
    if not target.exists():
        sys.exit("ERROR: 找不到 res/values/strings.xml")
    text = target.read_text(encoding="utf-8")
    name = "chatreplacer_a11y_description"
    if f'name="{name}"' in text:
        return
    entry = f'    <string name="{name}">仅读取微信/QQ聊天页顶部会话名，用于按会话启用替换规则</string>\n'
    if "</resources>" not in text:
        sys.exit("ERROR: strings.xml 中找不到 </resources>")
    target.write_text(text.replace("</resources>", entry + "</resources>", 1), encoding="utf-8")
    print(f"[strings] 已添加 {name}")


def patch_manifest():
    manifest = APP / "AndroidManifest.xml"
    text = manifest.read_text(encoding="utf-8")
    if "SessionObserverService" in text:
        print("[manifest] 已包含，跳过")
        return
    snippet = (ROOT / "AndroidManifest.snippet.xml").read_text(encoding="utf-8")
    snippet = re.sub(r"<!--.*?-->", "", snippet, flags=re.S)
    snippet = snippet.replace('android:name=".replacer.', f'android:name="{PKG}.')
    snippet = "\n".join(line for line in snippet.splitlines() if line.strip())
    if "</application>" not in text:
        sys.exit("ERROR: AndroidManifest.xml 中找不到 </application>")
    text = text.replace("</application>", snippet + "\n    </application>", 1)
    manifest.write_text(text, encoding="utf-8")
    print("[manifest] 已合并服务、Provider、设置页声明")


def add_import(text: str) -> str:
    line = f"import {PKG}.ReplacerBridge"
    if line in text:
        return text
    lines = text.splitlines(keepends=True)
    for i, l in enumerate(lines):
        if l.startswith("package "):
            lines.insert(i + 1, "\n" + line + "\n")
            return "".join(lines)
    return text


def wrap_commit_calls(text: str):
    """在 commitText( 的第一个参数外包一层 ReplacerBridge.transform。"""
    call = "commitText("
    out = []
    idx = 0
    count = 0
    while True:
        pos = text.find(call, idx)
        if pos < 0:
            out.append(text[idx:])
            break
        start = pos + len(call)
        depth = 0
        in_str = False
        in_char = False
        escape = False
        end = start
        for j in range(start, len(text)):
            c = text[j]
            if escape:
                escape = False
                continue
            if c == "\\" and (in_str or in_char):
                escape = True
                continue
            if c == '"' and not in_char:
                in_str = not in_str
                continue
            if c == "'" and not in_str:
                in_char = not in_char
                continue
            if in_str or in_char:
                continue
            if c in "([{":
                depth += 1
            elif c in ")]}":
                if depth == 0:
                    end = j
                    break
                depth -= 1
            elif c == "," and depth == 0:
                end = j
                break
        arg = text[start:end].strip()
        if arg and not arg.startswith("ReplacerBridge.transform") and arg != '""':
            out.append(text[idx:start])
            out.append(f"ReplacerBridge.transform(currentInputEditorInfo, {arg})")
            count += 1
            idx = end
        else:
            out.append(text[idx:end])
            idx = end
    return "".join(out), count


def patch_ime():
    """只修改 FcitxInputMethodService 中 CommitStringEvent 的上屏调用，避免误改其它文件。"""
    target = APP / "java" / "org" / "fcitx" / "fcitx5" / "android" / "input" / "FcitxInputMethodService.kt"
    if not target.exists():
        sys.exit("ERROR: 找不到 FcitxInputMethodService.kt")
    text = target.read_text(encoding="utf-8")
    if "ReplacerBridge.transform" in text:
        print("[patch] 已接入，跳过")
        return
    marker = "is FcitxEvent.CommitStringEvent -> {"
    pos = text.find(marker)
    if pos < 0:
        sys.exit("ERROR: 找不到 CommitStringEvent 分支")
    end = text.find("\n            }", pos)
    if end < 0:
        sys.exit("ERROR: 找不到 CommitStringEvent 分支结束")
    block = text[pos:end]
    patched_block, n = wrap_commit_calls(block)
    if n == 0:
        sys.exit("ERROR: CommitStringEvent 分支内未找到 commitText 调用")
    patched = text[:pos] + patched_block + text[end:]
    patched = add_import(patched)
    target.write_text(patched, encoding="utf-8")
    print(f"[patch] FcitxInputMethodService.kt: CommitStringEvent 分支 {n} 处 commitText")


if __name__ == "__main__":
    copy_module()
    copy_resources()
    merge_strings()
    patch_manifest()
    patch_ime()
    print("[done] ChatReplacer 集成完成")
