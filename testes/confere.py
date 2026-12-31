"""Recusa um APK público que contenha os dados da câmera. Uso: confere.py app.apk camera.properties"""
import re, sys, zipfile
z = zipfile.ZipFile(sys.argv[1]); tudo = b"\n".join(z.read(n) for n in z.namelist())
d = dict(l.rstrip("\n").split("=", 1) for l in open(sys.argv[2]) if "=" in l and l[0] != "#")
v = {k: re.sub(r"\\(.)", r"\1", d[k]).encode() for k in ("usuario", "senha", "ip")}
if v["ip"] in tudo or v["usuario"] + b"\n" + v["senha"] in tudo or (len(v["senha"]) >= 6 and v["senha"] in tudo): raise SystemExit("NÃO PUBLICAR: o APK contém dados da câmera")
print("sem dados da câmera")
