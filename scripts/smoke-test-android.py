#!/usr/bin/env python3
"""Run a real APK on a fresh, disposable Android emulator. Never clears real-device data."""
import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "ru.ife1kx.fynetrack"
parser = argparse.ArgumentParser()
parser.add_argument("--apk", required=True)
parser.add_argument("--serial", required=True)
parser.add_argument("--output", default="smoke-results")
args = parser.parse_args()
if not args.serial.startswith("emulator-") or os.environ.get("FYNE_DISPOSABLE_EMULATOR") != "1":
    raise SystemExit("Use a fresh emulator only; set FYNE_DISPOSABLE_EMULATOR=1 explicitly.")
out = Path(args.output)
out.mkdir(parents=True, exist_ok=True)
adb = ["adb", "-s", args.serial]

def command(*parts, timeout=60, binary=False):
    result = subprocess.run(adb + list(parts), check=True, capture_output=True, timeout=timeout)
    return result.stdout if binary else result.stdout.decode("utf-8", errors="replace").strip()

def shell(*parts, timeout=60):
    return command("shell", *parts, timeout=timeout)

def tree():
    shell("uiautomator", "dump", "/sdcard/fyne-smoke.xml", timeout=35)
    raw = command("exec-out", "cat", "/sdcard/fyne-smoke.xml", binary=True)
    return ET.fromstring(raw)

def find(predicate, timeout=45):
    end = time.monotonic() + timeout
    last = None
    while time.monotonic() < end:
        try:
            root = tree()
            last = root
            found = next((node for node in root.iter("node") if predicate(node)), None)
            if found is not None:
                return found
        except (ET.ParseError, subprocess.SubprocessError):
            pass
        time.sleep(1)
    if last is not None:
        (out / "last-hierarchy.xml").write_bytes(ET.tostring(last, encoding="utf-8"))
    raise AssertionError("Expected UI node not found")

def label(name):
    return lambda node: node.get("text") == name or node.get("content-desc") == name

def tap_node(node):
    numbers = list(map(int, re.findall(r"\d+", node.get("bounds", ""))))
    assert len(numbers) == 4 and numbers[2] > numbers[0] and numbers[3] > numbers[1], node.attrib
    shell("input", "tap", str((numbers[0] + numbers[2]) // 2), str((numbers[1] + numbers[3]) // 2))

def tap(name):
    tap_node(find(label(name)))
    time.sleep(1)

def screen(name):
    (out / f"{name}.png").write_bytes(command("exec-out", "screencap", "-p", binary=True))

def launch():
    result = shell("cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", PACKAGE)
    component = next((line for line in result.splitlines() if line.startswith(PACKAGE + "/")), None)
    if not component:
        raise AssertionError(f"No launcher alias resolved: {result}")
    started = shell("am", "start", "-W", "-n", component)
    assert "Error" not in started and "Status: ok" in started, started
    find(label("Ожидаемые"))
    return component

def enter_field(index, value):
    root = tree()
    fields = [n for n in root.iter("node") if n.get("class") == "android.widget.EditText"]
    assert len(fields) > index, f"Expected editable field {index}: {len(fields)}"
    tap_node(fields[index])
    shell("input", "text", value)
    # Hide the on-screen keyboard; only then proceed.
    shell("input", "keyevent", "4")
    time.sleep(1)

try:
    # Fresh emulator: fail if the package is already installed. No pm clear or uninstall.
    assert f"package:{PACKAGE}" not in shell("pm", "list", "packages", PACKAGE).splitlines(), "Refusing to overwrite an existing installation"
    command("logcat", "-c")
    print(command("install", args.apk, timeout=180), flush=True)
    shell("input", "keyevent", "82")
    initial = launch()
    print(f"Cold launch: {initial}", flush=True)
    screen("01-home")
    tap("Добавить расход")
    find(label("Новый расход"))
    enter_field(0, "123.45")
    enter_field(1, "SmokeTestExpense")
    tap("Готово")
    find(lambda node: "SmokeTestExpense" in (node.get("text", "") + node.get("content-desc", "")))
    screen("02-expense")
    shell("input", "keyevent", "3")
    time.sleep(2)
    shell("am", "force-stop", PACKAGE)
    relaunched = launch()
    find(lambda node: "SmokeTestExpense" in (node.get("text", "") + node.get("content-desc", "")))
    print(f"Expense persisted after relaunch: {relaunched}", flush=True)
    tap("Отчёты")
    find(label("Статистика"))
    find(label("Отчёт"))
    screen("03-report")
    tap("Назад")
    tap("Настройки")
    find(label("Тема"))
    screen("04-settings")
    tap("Назад")
    # Switch to the actual-expenses list, verifying both navigation states.
    tap("Реальные")
    find(label("Пока нет реальных расходов"))
    screen("05-actual")
    print("PASS: APK install, launcher, expense creation, persistence, report, settings and mode switch", flush=True)
finally:
    logs = command("logcat", "-d", "-v", "threadtime", timeout=60)
    (out / "logcat.txt").write_text(logs, encoding="utf-8")
    if re.search(r"FATAL EXCEPTION[^\n]*\n(?:[^\n]*\n){0,5}[^\n]*Process: ru\.ife1kx\.fynetrack", logs):
        raise AssertionError("Crash in FyneTrack; see logcat.txt")
