"""Câmera de mentira (porta 8554) com imagem de teste. Responde para quem furou o NAT, como o emulador precisa."""
import re, socket, subprocess, sys, threading, time
QPS = sys.argv[1] if len(sys.argv) > 1 else "15"  # 5 alivia o PC quando o emulador engasga
v = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); v.bind(("127.0.0.1", 8600)); destino = [None]
def furo():
    while True:
        _, destino[0] = v.recvfrom(100)
threading.Thread(target=furo, daemon=True).start()
e = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); e.bind(("127.0.0.1", 8610))
subprocess.Popen(("ffmpeg -v error -re -f lavfi -i testsrc2=s=640x720:r=QPS -c:v libx265 -preset ultrafast -tune zerolatency -x265-params keyint=10:repeat-headers=1:log-level=none -f rtp -payload_type 96 rtp://127.0.0.1:8610?pkt_size=1200").replace("QPS", QPS).split(), stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)
def repassa():
    while True:
        b = e.recv(2000)
        if destino[0]: v.sendto(b, destino[0])
threading.Thread(target=repassa, daemon=True).start()
def cliente(c):
    f = c.makefile("rb"); t0 = time.time()
    while (l := f.readline()):
        m = l.split()[0].decode(); h = {}
        while (x := f.readline().strip()): k, _, y = x.decode().partition(":"); h[k.lower()] = y.strip()
        r = "200 OK"; x = ""; corpo = ""
        if m == "DESCRIBE" and "authorization" not in h: r = "401 Unauthorized"; x = 'WWW-Authenticate: Digest realm="HIipCamera", nonce="abc"\r\n'
        elif m == "DESCRIBE": corpo = "v=0\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H265/90000\r\na=control:track1\r\n"
        elif m == "SETUP": x = "Session: 1\r\nTransport: " + h["transport"] + ";server_port=8600-8601\r\n"
        print(f"{time.time()-t0:.2f}s {m} {r}", flush=True)
        c.sendall(f"RTSP/1.0 {r}\r\nCSeq: {h['cseq']}\r\n{x}Content-Length: {len(corpo)}\r\n\r\n{corpo}".encode())
def motor():
    """Movimento ONVIF de mentira: aceita tudo e anota a direção."""
    o = socket.create_server(("127.0.0.1", 5000))
    while True:
        c = o.accept()[0]; b = b""
        while b"</s:Envelope>" not in b and (x := c.recv(4096)): b += x
        print("moveu", re.findall(rb'[xy]="[-.\d]+"', b), flush=True); c.sendall(b"HTTP/1.1 200 OK\r\n\r\n<ContinuousMoveResponse/>"); c.close()
threading.Thread(target=motor, daemon=True).start()
s = socket.create_server(("127.0.0.1", 8554))
while True: threading.Thread(target=cliente, args=(s.accept()[0],), daemon=True).start()
