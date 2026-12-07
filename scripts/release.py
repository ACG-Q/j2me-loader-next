#!/usr/bin/env python3
"""发版脚本：更新版本号、提交、打 tag 并推送，由 GitHub Actions 完成构建与发布。

用法示例：

    python scripts/release.py --bump patch
    python scripts/release.py 1.9.2
    python scripts/release.py 1.9.2 --yes

脚本只修改 app/build.gradle 中的 versionCode 与 versionName，随后执行
commit、tag 和 push。推送 tag 会触发 .github/workflows/release.yml。
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GRADLE_FILE = ROOT / "app" / "build.gradle"
VERSION_CODE_RE = re.compile(r"^(\s*)versionCode\s+(\d+)\s*$", re.MULTILINE)
VERSION_NAME_RE = re.compile(r'^(\s*)versionName\s+"([^"]+)"\s*$', re.MULTILINE)


class ReleaseError(RuntimeError):
    """发版流程无法继续时抛出。"""


def git(*args: str, check: bool = True) -> str:
    result = subprocess.run(
        ["git", *args],
        cwd=ROOT,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if check and result.returncode != 0:
        message = (result.stderr or result.stdout).strip()
        raise ReleaseError(f"git {' '.join(args)} 失败：{message}")
    return result.stdout.strip()


def read_gradle() -> str:
    if not GRADLE_FILE.is_file():
        raise ReleaseError(f"找不到 {GRADLE_FILE}")
    with GRADLE_FILE.open(encoding="utf-8", newline="") as handle:
        return handle.read()


def parse_version(text: str) -> tuple[int, str]:
    code_match = VERSION_CODE_RE.search(text)
    name_match = VERSION_NAME_RE.search(text)
    if not code_match or not name_match:
        raise ReleaseError("无法从 app/build.gradle 解析 versionCode / versionName")
    return int(code_match.group(2)), name_match.group(2)


def bump_name(current: str, level: str) -> str:
    parts = current.split(".")
    if len(parts) != 3 or not all(part.isdigit() for part in parts):
        raise ReleaseError(f"当前 versionName 不是 x.y.z 格式：{current}")
    major, minor, patch = (int(part) for part in parts)
    if level == "major":
        major, minor, patch = major + 1, 0, 0
    elif level == "minor":
        minor, patch = minor + 1, 0
    else:
        patch += 1
    return f"{major}.{minor}.{patch}"


def write_version(text: str, version_code: int, version_name: str) -> str:
    text, code_count = VERSION_CODE_RE.subn(
        lambda match: f"{match.group(1)}versionCode {version_code}", text, count=1
    )
    text, name_count = VERSION_NAME_RE.subn(
        lambda match: f'{match.group(1)}versionName "{version_name}"', text, count=1
    )
    if code_count != 1 or name_count != 1:
        raise ReleaseError("替换版本号失败，请检查 app/build.gradle 的写法")
    return text


def ensure_repo_state(version_name: str) -> None:
    branch = git("rev-parse", "--abbrev-ref", "HEAD")
    if branch != "master":
        raise ReleaseError(f"当前分支是 {branch}，请切换到 master 后重试")

    if not git("remote", "get-url", "origin", check=False):
        raise ReleaseError("没有配置 origin 远程仓库")

    dirty = git("status", "--porcelain")
    if dirty:
        raise ReleaseError("工作区有未提交的改动，请先提交或清理：\n" + dirty)

    tag = f"v{version_name}"
    if git("tag", "--list", tag):
        raise ReleaseError(f"tag {tag} 已存在，请换一个版本号")

    git("fetch", "origin", "master", check=False)


def confirm(version_code: int, version_name: str) -> None:
    print("即将执行：")
    print(f"  versionCode {version_code}")
    print(f'  versionName "{version_name}"')
    print(f"  commit: chore(release): v{version_name}")
    print(f"  tag:    v{version_name}")
    print("  push:   master 与 tag，随后 GitHub Actions 自动构建并发布")
    answer = input("继续？[y/N] ").strip().lower()
    if answer not in {"y", "yes"}:
        raise ReleaseError("已取消")


def main() -> int:
    parser = argparse.ArgumentParser(description="更新版本号、提交、打 tag 并推送")
    parser.add_argument("version", nargs="?", help="新的版本号，例如 1.9.2")
    parser.add_argument(
        "--bump",
        choices=("major", "minor", "patch"),
        help="在当前版本号上自增",
    )
    parser.add_argument("--version-code", type=int, help="手动指定 versionCode")
    parser.add_argument("--dry-run", action="store_true", help="只展示变更，不写文件、不提交")
    parser.add_argument("-y", "--yes", action="store_true", help="跳过确认")
    args = parser.parse_args()

    if bool(args.version) == bool(args.bump):
        parser.error("请提供新版本号或 --bump 之一")

    try:
        text = read_gradle()
        current_code, current_name = parse_version(text)
        target_name = args.version or bump_name(current_name, args.bump)
        if not re.fullmatch(r"\d+\.\d+\.\d+", target_name):
            raise ReleaseError(f"版本号格式应为 x.y.z：{target_name}")
        if tuple(map(int, target_name.split("."))) <= tuple(map(int, current_name.split("."))):
            raise ReleaseError(f"新版本 {target_name} 必须大于当前版本 {current_name}")

        target_code = args.version_code or current_code + 1
        if target_code <= current_code:
            raise ReleaseError(f"versionCode {target_code} 必须大于当前 {current_code}")

        updated = write_version(text, target_code, target_name)

        if args.dry_run:
            print(f"versionCode {current_code} -> {target_code}")
            print(f'versionName "{current_name}" -> "{target_name}"')
            print("dry-run：未修改文件、未提交、未推送")
            return 0

        ensure_repo_state(target_name)
        if not args.yes:
            confirm(target_code, target_name)

        with GRADLE_FILE.open("w", encoding="utf-8", newline="") as handle:
            handle.write(updated)

        git("add", str(GRADLE_FILE.relative_to(ROOT)))
        git("commit", "-m", f"chore(release): v{target_name}")
        git("tag", "-a", f"v{target_name}", "-m", f"v{target_name}")

        try:
            git("push", "origin", "HEAD")
            git("push", "origin", f"v{target_name}")
        except ReleaseError:
            print("推送失败。本地提交与 tag 已保留，可修复网络后手动重试：", file=sys.stderr)
            print(f"  git push origin HEAD && git push origin v{target_name}", file=sys.stderr)
            return 1

        remote = git("remote", "get-url", "origin")
        slug = re.sub(r"^git@github\.com:|^https://github\.com/|\.git$", "", remote)
        print(f"v{target_name} 已推送（{target_code}）。")
        print(f"构建进度：https://github.com/{slug}/actions")
        return 0
    except ReleaseError as error:
        print(f"错误：{error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
