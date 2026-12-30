#!/usr/bin/env bash
# Stage helper: upload local project changes to GitHub in one step.
#
#   scripts/sync-github.sh "feat: 你的修改说明"
#
# Steps: git add -A -> git commit -m "<说明>" (if there are staged changes)
#        -> git push -u origin <current branch> -> git push origin --tags
# It never force-pushes and refuses to stage a tracked .env.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  echo "Not a git repository: $ROOT_DIR" >&2
  exit 2
fi

MSG="${1:-}"
if [[ -z "$MSG" ]]; then
  echo "用法: scripts/sync-github.sh \"提交说明\"  (例如: scripts/sync-github.sh \"feat: 调整客户列表\")" >&2
  exit 2
fi

BRANCH="$(git branch --show-current)"
if [[ -z "$BRANCH" ]]; then
  echo "当前处于 detached HEAD，请先切换到分支（如 main）再同步。" >&2
  exit 2
fi

if ! git remote get-url origin >/dev/null 2>&1; then
  echo "没有名为 origin 的远程仓库。先执行: git remote add origin <GitHub 仓库地址>" >&2
  exit 2
fi

git add -A
if git diff --cached --name-only --diff-filter=ACMR | grep -Eq '(^|/)\.env$'; then
  echo "检测到 .env 被暂存；.env 不应提交到 GitHub。已停止，请 git restore --staged .env。" >&2
  exit 1
fi

if git diff --cached --quiet; then
  echo "没有新的本地改动需要提交；继续把已有提交/tag 同步到 origin。"
else
  git commit -m "$MSG"
fi

git push -u origin "$BRANCH"
git push origin --tags

echo "已同步到 GitHub: $(git remote get-url origin) | branch=${BRANCH} | HEAD=$(git rev-parse --short HEAD)"
git status --short --branch | head -5
