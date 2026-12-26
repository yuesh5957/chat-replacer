#!/usr/bin/env python3
"""把 Gradle 失败日志的尾部转成 GitHub Actions error annotation，便于公开读取。"""
import sys
from pathlib import Path

log = Path(sys.argv[1] if len(sys.argv) > 1 else "/tmp/chatreplacer-build.log")
lines = log.read_text(encoding="utf-8", errors="replace").splitlines()[-90:] if log.exists() else ["build log not found"]
msg = "\n".join(lines).replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
print(f"::error title=Gradle build failed::{msg}")
