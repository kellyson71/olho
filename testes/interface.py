"""Roteiro da interface no emulador-5554 com testes/camera_falsa.py ligada. Uso: interface.py <apk> 1|2|3 (3: derruba a câmera falsa, unidade ct-camera, e espera voltar). Não usa a câmera real."""
import os, re, subprocess, sys, time
A = [os.path.expanduser("~/Android/Sdk/platform-tools/adb"), "-s", "emulator-5554"]; P = "br.kr.olho"
def adb(*a): return subprocess.run(A + list(a), stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=40).stdout
def sh(*a): return adb("shell", *a)
def itens():
    sh("uiautomator", "dump", "/sdcard/u.xml"); r = []
    for n in re.findall(r"<node [^>]*>", sh("cat", "/sdcard/u.xml")):
        g = lambda k: (re.search(rf'\b{k}="([^"]*)"', n) or [0, ""])[1]
        a = list(map(int, re.findall(r"\d+", g("bounds")))); r.append((g("text"), g("content-desc"), g("class"), ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)))
    return r
def nomes(): return [i[0] or i[1] for i in itens() if i[0] or i[1]]
def acha(t):
    for i in itens():
        if t in (i[0], i[1]): return i[3]
    raise SystemExit(f"não achei {t!r}: {nomes()}")
def tap(x, y): sh("input", "tap", str(x), str(y))
def toca(t): tap(*acha(t))
def foto(n): open(f"/tmp/olho-{n}.png", "wb").write(subprocess.run(A + ["exec-out", "screencap", "-p"], capture_output=True).stdout)
def duplo(x, y):
    """O monkey manda os dois toques no mesmo processo; dois `input` passam dos 300 ms do toque duplo."""
    sh(f"printf 'type= raw events\\ncount= 1\\nspeed= 1.0\\nstart data >>\\nTap({x},{y},40)\\nUserWait(80)\\nTap({x},{y},40)\\n' > /sdcard/duplo.txt; monkey -f /sdcard/duplo.txt 1")
def espera(t, s=12):
    a = time.time()
    while time.time() - a < s:
        if t in nomes(): return round(time.time() - a, 1)
    return None
def quadros():
    sh("dumpsys", "gfxinfo", P, "reset"); time.sleep(4); return re.search(r"Total frames rendered: (\d+)", sh("dumpsys", "gfxinfo", P))[1]
W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm", "size"))[-1]); X, Y = W * 2 // 5, H * 2 // 5
if sys.argv[2] == "1":
    adb("root"); time.sleep(2); sh("iptables", "-t", "nat", "-F", "OUTPUT"); sh("iptables", "-t", "nat", "-A", "OUTPUT", "-p", "tcp", "-d", "10.0.2.2", "--dport", "554", "-j", "DNAT", "--to-destination", "10.0.2.2:8554")
    adb("uninstall", P); print(adb("install", sys.argv[1]).strip()[-7:]); sh("logcat", "-c"); sh("am", "start", "-W", "-n", P + "/.Tela"); time.sleep(2); foto("1-folha")
    for n, v in (("Endereço", "10.0.2.2"), ("Usuário", "teste"), ("Senha", "teste")):
        x = [i for i in itens() if i[1] == n and i[2].endswith("EditText")][0][3]; tap(*x); time.sleep(.6); sh("input", "text", v)
    foto("2-teclado"); toca("Conectar"); time.sleep(.5); foto("3-conecta"); print("ao vivo em", espera("Ao vivo"), "s"); time.sleep(1); foto("4-vivo")
    print("quadros da interface em 4 s com o vídeo no ar:", quadros())
elif sys.argv[2] == "3":
    cam = lambda o: subprocess.run(["systemctl", "--user", "kill", "-s", o, "ct-camera"])
    def some(t, s=12):
        a = time.time()
        while time.time() - a < s:
            if t not in nomes(): return round(time.time() - a, 1)
    print("antes:", nomes()[:3]); cam("STOP"); print("percebeu em", some("Ao vivo"), "s"); foto("9-queda"); print("na queda:", nomes()); time.sleep(4); foto("9b-queda"); print("depois:", nomes())
    cam("CONT"); print("voltou em", espera("Ao vivo", 15), "s"); time.sleep(1); foto("9c-volta"); print("na volta:", nomes()[:3])
else:
    adb("shell", "am", "force-stop", P); subprocess.Popen(A + ["shell", "screenrecord", "--time-limit", "9", "--bit-rate", "8000000", "/sdcard/abre.mp4"], stdin=subprocess.DEVNULL); time.sleep(1); print(re.findall(r"TotalTime: \d+", sh("am", "start", "-W", "-n", P + "/.Tela"))); time.sleep(9); adb("pull", "/sdcard/abre.mp4", "/tmp/olho-abre.mp4")
    x, y = acha("Mover para a direita"); subprocess.Popen(A + ["shell", "input", "swipe", *map(str, (x, y, x, y, 1500))], stdin=subprocess.DEVNULL); time.sleep(.5); foto("5-seta"); time.sleep(2.5); print("movimentos recebidos:", subprocess.run("journalctl --user -u ct-camera -o cat --no-pager | grep -c moveu", shell=True, capture_output=True, text=True).stdout.strip())
    duplo(X, Y); time.sleep(1); foto("6-zoom"); duplo(X, Y); time.sleep(1); foto("6b-volta")
    tap(X, Y); time.sleep(1); print("escondido:", nomes()); tap(X, Y); time.sleep(1)
    toca("Ajustes"); time.sleep(.8); foto("7-ajustes"); sh("input", "keyevent", "4"); time.sleep(.6); print("voltar fecha a folha:", "Dados da câmera" not in nomes(), "| app aberto:", P in sh("dumpsys", "window", "displays").split("mCurrentFocus")[-1][:120])
    toca("HD"); print("HD ao vivo em", espera("Ao vivo"), "s"); toca("Som"); sh("settings", "put", "system", "accelerometer_rotation", "1"); adb("emu", "rotate"); time.sleep(3); foto("8-deitado"); [adb("emu", "rotate") for _ in range(3)]
print("falhas:", [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if "olho" in l or "Exception" in l][:4] or "nenhuma")
