"""Vérifie que chaque texte de l'application a ses traductions, sans oubli ni reste."""
import ast
import os
import re
import sys

SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src")
sys.dont_write_bytecode = True
sys.path.insert(0, SRC)
from langues import TEXTES, choisir  # noqa: E402

constantes, appels = set(), set()
for nom in ("moteur.py", "interface.py", "icone.py"):
    with open(os.path.join(SRC, nom), encoding="utf-8") as f:
        arbre = ast.parse(f.read())
    for n in ast.walk(arbre):
        if isinstance(n, ast.Constant) and isinstance(n.value, str):
            constantes.add(n.value)
        if isinstance(n, ast.Call) and getattr(n.func, "id", "") == "tr" \
                and isinstance(n.args[0], ast.Constant):
            appels.add(n.args[0].value)
        # Textes gardés en français dans des données, traduits à l'affichage.
        if isinstance(n, ast.Call) and getattr(n.func, "id", "") == "passer_en_secours":
            appels.add(n.args[1].value)
        if isinstance(n, ast.Dict):
            appels |= {v.value for k, v in zip(n.keys, n.values)
                       if getattr(k, "value", "") == "detail"}
        if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "PHASES":
            appels |= {c.value for c in ast.walk(n.value) if isinstance(c, ast.Constant)
                       and c.value[0].isupper()}
fautes = [f"sans traduction : {t}" for t in appels if t and t not in TEXTES]
fautes += [f"plus utilisé : {t}" for t in TEXTES if t not in constantes]
for fr, trads in TEXTES.items():
    for langue, t in zip(("es", "en"), trads, strict=True):
        if t.count("{}") != fr.count("{}") or not t:
            fautes.append(f"{langue}, {{}} : {t}")
        if re.search(r"[&<>]", t):  # GTK y verrait du balisage
            fautes.append(f"{langue}, balisage : {t}")
for env, attendu in [
        ({"LANG": "fr_CA.UTF-8"}, "fr"), ({"LANG": "es_MX.UTF-8"}, "es"),
        ({"LANG": "de_DE.UTF-8"}, "en"), ({}, "en"), ({"LANG": "C.UTF-8"}, "en"),
        ({"LANG": "de_DE.UTF-8", "LANGUAGE": "ca:es:en"}, "es"),
        ({"LANG": "C", "LANGUAGE": "fr"}, "en"),
        ({"LANG": "en_US.UTF-8", "LC_MESSAGES": "fr_FR.UTF-8"}, "fr"),
        ({"LANG": "fr_FR.UTF-8", "LC_ALL": "es_ES.UTF-8"}, "es")]:
    if choisir(env) != attendu:
        fautes.append(f"langue pour {env} : {choisir(env)}, attendue {attendu}")
print("\n".join(fautes) or f"{len(TEXTES)} textes traduits, tout est bon")
sys.exit(bool(fautes))
