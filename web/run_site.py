#!/usr/bin/env python3
"""Запуск веб-каталога аудиокниг (Node.js сервер)."""

import os
import platform
import subprocess
import sys
from pathlib import Path

PORT = 3000


def free_port(port: int) -> bool:
    """Освобождает порт, завершая процесс, который его слушает. Возвращает True, если порт был занят и процесс завершён."""
    system = platform.system()
    try:
        if system == "Windows":
            r = subprocess.run(
                ["netstat", "-ano"],
                capture_output=True,
                text=True,
                creationflags=subprocess.CREATE_NO_WINDOW if hasattr(subprocess, "CREATE_NO_WINDOW") else 0,
            )
            if r.returncode != 0:
                return False
            pids = set()
            for line in r.stdout.splitlines():
                if f":{port}" in line and "LISTENING" in line:
                    parts = line.split()
                    if parts:
                        pids.add(parts[-1])
            for pid in pids:
                subprocess.run(["taskkill", "/PID", pid, "/F"], capture_output=True)
            return bool(pids)
        else:
            # Linux, macOS: убить процесс по порту
            r = subprocess.run(
                ["lsof", "-ti", f":{port}"],
                capture_output=True,
                text=True,
            )
            if r.returncode != 0 or not r.stdout.strip():
                return False
            for pid in r.stdout.strip().split():
                subprocess.run(["kill", "-9", pid], capture_output=True)
            return True
    except (FileNotFoundError, PermissionError):
        return False


def main():
    script_dir = Path(__file__).resolve().parent
    os.chdir(script_dir)

    if not (script_dir / "node_modules").exists():
        print("Установка зависимостей (npm install)...")
        r = subprocess.run("npm install", shell=True)
        if r.returncode != 0:
            print("Ошибка: установите Node.js с https://nodejs.org и выполните в папке web: npm install")
            sys.exit(1)

    if free_port(PORT):
        print(f"Порт {PORT} был занят — процесс завершён.")

    print(f"Запуск сервера: http://localhost:{PORT}")
    subprocess.run("npm start", shell=True)


if __name__ == "__main__":
    main()
