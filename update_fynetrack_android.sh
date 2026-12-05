#!/usr/bin/env bash
set -Eeuo pipefail

REPO_URL="https://github.com/Fe1kX802/FyneTrack_Adnroid.git"
BRANCH="main"
PROJECT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
PROJECT_NAME="FyneTrack_Adnroid"
PARENT_DIR="$(dirname -- "$PROJECT_DIR")"
TEMP_DIR=""
BACKUP_DIR=""

cleanup() {
  [[ -n "$TEMP_DIR" && -d "$TEMP_DIR" ]] && rm -rf -- "$TEMP_DIR"
  if [[ -n "$BACKUP_DIR" && -d "$BACKUP_DIR" && ! -d "$PROJECT_DIR" ]]; then
    mv -- "$BACKUP_DIR" "$PROJECT_DIR"
  fi
}
trap cleanup EXIT

command -v git >/dev/null 2>&1 || { echo "Ошибка: git не установлен." >&2; exit 1; }
mkdir -p -- "$PARENT_DIR"

REMOTE_SHA="$(git ls-remote "$REPO_URL" "refs/heads/$BRANCH" | awk 'NR==1 {print $1}')"
[[ -n "$REMOTE_SHA" ]] || { echo "Ошибка: не удалось получить main с GitHub. Проверь интернет и доступ к репозиторию." >&2; exit 1; }

LOCAL_SHA=""
if [[ -d "$PROJECT_DIR/.git" ]]; then
  LOCAL_SHA="$(git -C "$PROJECT_DIR" rev-parse HEAD 2>/dev/null || true)"
  if [[ "$LOCAL_SHA" == "$REMOTE_SHA" ]] && [[ -z "$(git -C "$PROJECT_DIR" status --porcelain 2>/dev/null || true)" ]]; then
    echo "FyneTrack Android уже актуален (main: ${REMOTE_SHA:0:12})."
    exit 0
  fi
fi

TEMP_DIR="$(mktemp -d "$PARENT_DIR/.fynetrack-android-update.XXXXXX")"
echo "Скачиваю актуальный FyneTrack Android из origin/$BRANCH..."
git clone --depth 1 --single-branch --branch "$BRANCH" "$REPO_URL" "$TEMP_DIR/$PROJECT_NAME"

cd -- "$PARENT_DIR"
BACKUP_DIR="$PARENT_DIR/.fynetrack-android-old.$$"
if [[ -e "$PROJECT_DIR" ]]; then
  echo "Заменяю старую папку проекта. Локальные изменения и неотслеживаемые файлы будут удалены."
  mv -- "$PROJECT_DIR" "$BACKUP_DIR"
fi

if mv -- "$TEMP_DIR/$PROJECT_NAME" "$PROJECT_DIR"; then
  [[ -n "$BACKUP_DIR" && -d "$BACKUP_DIR" ]] && rm -rf -- "$BACKUP_DIR"
  BACKUP_DIR=""
  echo "Готово: $PROJECT_DIR"
  echo "Коммит: $(git -C "$PROJECT_DIR" rev-parse --short HEAD)"
else
  echo "Ошибка замены проекта. Восстанавливаю предыдущую папку." >&2
  exit 1
fi
