#!/usr/bin/python3 -I
"""Touche à l'écran de l'émulateur l'élément portant un texte : toucher.py SERIE TEXTE. Avec un 3e argument, vérifie seulement."""
import re
import subprocess
import sys
import time

serie, texte = sys.argv[1:3]
adb = ["adb", "-s", serie]
for essai in range(6):
    subprocess.run([*adb, "shell", "uiautomator", "dump", "/sdcard/e.xml"], capture_output=True)
    xml = subprocess.run([*adb, "shell", "cat", "/sdcard/e.xml"], capture_output=True, text=True).stdout
    for noeud in re.findall(r"<node [^>]*>", xml):
        noeud = noeud.replace("&apos;", "'")
        if re.search(f'(text|content-desc)="{re.escape(texte)}"', noeud, re.I):
            if len(sys.argv) == 3:
                a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', noeud).groups())
                subprocess.run([*adb, "shell", "input", "tap", str((a + c) // 2), str((b + d) // 2)])
            sys.exit(0)
    time.sleep(1)
print(f"« {texte} » introuvable. À l'écran :", re.findall(r'text="([^"]+)"', xml))
sys.exit(1)
