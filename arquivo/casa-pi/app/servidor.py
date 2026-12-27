"""TitoFlix Casa. So biblioteca padrao do Python.
A TV manda nomes de canais; daqui saem guia, legendas e estilo. Login do IPTV nunca passa por aqui."""
import base64, gzip, hashlib, hmac, io, json, os, re, secrets, sqlite3, threading, time, unicodedata, urllib.error, urllib.parse, urllib.request, zipfile
import xml.etree.ElementTree as ET
from datetime import datetime, timezone, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DADOS = os.environ.get("DADOS", "/dados"); PORTA = int(os.environ.get("PORTA", "8787")); AGENTE = "TitoFlix v0.4"
OS_API = os.environ.get("OS_API", "https://api.opensubtitles.com/api/v1"); SD_API = os.environ.get("SD_API", "https://api.subdl.com/api/v1/subtitles"); SD_ARQ = os.environ.get("SD_ARQ", "https://dl.subdl.com")
REPO = "https://raw.githubusercontent.com/limaalef/BrazilTVEPG/refs/heads/main/"
PADRAO = {"fontes": [{"nome": "Claro", "url": REPO + "claro.xml"}, {"nome": "Vivo", "url": REPO + "vivoplay.xml"}], "idiomas": ["pt-BR", "pt-PT", "en"],
          "estilo": {"tamanho": 3, "cor": "branco", "fundo": "sombra", "posicao": 1}}
IDIOMAS = {"pt-BR": ("pt-br", "BR_PT", "Português (Brasil)"), "pt-PT": ("pt-pt", "PT", "Português (Portugal)"), "en": ("en", "EN", "Inglês"), "es": ("es", "ES", "Espanhol"), "de": ("de", "DE", "Alemão"), "fr": ("fr", "FR", "Francês"), "it": ("it", "IT", "Italiano")}
os.umask(0o077); os.makedirs(DADOS, exist_ok=True)
trava = threading.RLock(); banco = sqlite3.connect(os.path.join(DADOS, "casa.db"), check_same_thread=False, isolation_level=None)
banco.executescript("""PRAGMA journal_mode=WAL;
CREATE TABLE IF NOT EXISTS conf(chave TEXT PRIMARY KEY, valor TEXT);
CREATE TABLE IF NOT EXISTS tv(token TEXT PRIMARY KEY, nome TEXT, desde INT, visto INT);
CREATE TABLE IF NOT EXISTS canal(id TEXT PRIMARY KEY, nome TEXT, chave TEXT, tem INT, visto INT);
CREATE TABLE IF NOT EXISTS regra(chave TEXT PRIMARY KEY, oculto INT DEFAULT 0, guia TEXT);
CREATE TABLE IF NOT EXISTS gcanal(id TEXT PRIMARY KEY, fonte TEXT, nome TEXT, chave TEXT);
CREATE TABLE IF NOT EXISTS programa(g TEXT, inicio INT, fim INT, titulo TEXT, descricao TEXT);
CREATE INDEX IF NOT EXISTS prog_i ON programa(g, inicio);
CREATE TABLE IF NOT EXISTS fonte(nome TEXT PRIMARY KEY, em INT, ate INT, canais INT, erro TEXT);
CREATE TABLE IF NOT EXISTS legenda(id TEXT PRIMARY KEY, texto BLOB, em INT);""")

def q(sql, *a):
    with trava: return banco.execute(sql, a).fetchall()
def conf(k, d=None):
    r = q("SELECT valor FROM conf WHERE chave=?", k); return json.loads(r[0][0]) if r else PADRAO.get(k, d)
def gravar(k, v): q("INSERT OR REPLACE INTO conf VALUES(?,?)", k, json.dumps(v, ensure_ascii=False))
class Erro(Exception):
    def __init__(s, m, cod=400): super().__init__(m); s.cod = cod

# ================= rede =================
class SoHttps(urllib.request.HTTPRedirectHandler):
    def redirect_request(s, req, fp, code, msg, h, novo):
        if req.full_url.startswith("https:") and not novo.startswith("https:"): raise urllib.error.URLError("redirecionamento sem https")
        r = super().redirect_request(req, fp, code, msg, h, novo)
        if r and urllib.parse.urlsplit(novo).hostname != urllib.parse.urlsplit(req.full_url).hostname:
            for k in ("Api-key", "Authorization"): r.headers.pop(k, None)  # a chave nao segue para outro servidor
        return r
abrir = urllib.request.build_opener(SoHttps)
def baixar(url, cab=None, corpo=None, limite=80 << 20, espera=60):
    req = urllib.request.Request(url, data=None if corpo is None else json.dumps(corpo).encode(), headers={"User-Agent": AGENTE, "Accept": "*/*", **({"Content-Type": "application/json"} if corpo is not None else {}), **(cab or {})})
    with abrir.open(req, timeout=espera) as r:
        d = r.read(limite + 1)
        if len(d) > limite: raise Erro("Arquivo grande demais.")
        return d

# ================= guia =================
QUALIDADE = re.compile(r"\b(uhd|fhd|hd|sd|4k|8k|h ?26[45]|hevc|full|hq|lq|alt|alternativo|opcao|1080p?|720p?|480p?)\b")
def chave(nome):
    s = unicodedata.normalize("NFD", nome.lower()); s = "".join(c for c in s if not unicodedata.combining(c))
    s = re.sub(r"[\[(].*?[\])]", " ", s).replace("&", " e ").replace("+", " plus ")
    s = QUALIDADE.sub(" ", re.sub(r"[^a-z0-9]+", " ", s)); s = re.sub(r"^\s*(br|canal)\s+(?=\S)", "", s)
    return re.sub(r"\s+", "", s) or re.sub(r"\W+", "", nome.lower())
def hora(s):
    m = re.match(r"(\d{14})\s*([+-]\d{4})?", s or "")
    if not m: return 0
    t = datetime.strptime(m[1], "%Y%m%d%H%M%S").replace(tzinfo=timezone.utc).timestamp(); z = m[2] or "+0000"
    return int(t - (1 if z[0] == "+" else -1) * (int(z[1:3]) * 3600 + int(z[3:5]) * 60))
atualizando = threading.Lock()
def ler_fonte(f):
    d = baixar(f["url"]); agora = int(time.time())
    fluxo = gzip.GzipFile(fileobj=io.BytesIO(d)) if d[:2] == b"\x1f\x8b" else io.BytesIO(d)
    canais, progs, ate, lido = {}, [], 0, 0
    if b"<!ENTITY" in d[:4096]: raise Erro("XML não aceito.")
    it = ET.iterparse(fluxo, events=("start", "end")); _, raiz = next(it)
    for ev, e in it:
        if ev != "end" or e.tag not in ("channel", "programme"): continue
        if e.tag == "channel": canais[e.get("id")] = (e.findtext("display-name") or e.get("id") or "").strip()
        else:
            i, z = hora(e.get("start")), hora(e.get("stop")); ate = max(ate, z)
            if i and z > max(i, agora - 7200) and i < agora + 72 * 3600 and z - i < 86400:
                t = (e.findtext("title") or "").strip(); s = (e.findtext("sub-title") or "").strip()
                progs.append((e.get("channel"), i, z, t + (": " + s if s and s.lower() not in t.lower() else ""), (e.findtext("desc") or "").strip()[:400]))
        lido += 1
        if lido > 600000: raise Erro("Guia grande demais.")
        raiz.clear()
    if not progs: raise Erro("Sem programação futura: a fonte está desatualizada.")
    pre = f["nome"] + ":"; vistos = set(); limpo = []
    for c, i, z, t, dsc in sorted(progs, key=lambda x: (x[0] or "", x[1])):
        if (c, i) in vistos: continue
        vistos.add((c, i)); limpo.append((pre + (c or ""), i, z, t, dsc))
    com = {x[0] for x in limpo}
    with trava:
        banco.execute("BEGIN")
        try:
            banco.execute("DELETE FROM programa WHERE g IN (SELECT id FROM gcanal WHERE fonte=?)", (f["nome"],)); banco.execute("DELETE FROM gcanal WHERE fonte=?", (f["nome"],))
            banco.executemany("INSERT OR REPLACE INTO gcanal VALUES(?,?,?,?)", [(pre + c, f["nome"], n, chave(n)) for c, n in canais.items() if pre + c in com])
            banco.executemany("INSERT INTO programa VALUES(?,?,?,?,?)", limpo)
            banco.execute("INSERT OR REPLACE INTO fonte VALUES(?,?,?,?,NULL)", (f["nome"], agora, ate, len(com))); banco.execute("COMMIT")
        except BaseException: banco.execute("ROLLBACK"); raise
def atualizar_guia():
    if not atualizando.acquire(blocking=False): return
    try:
        fontes = conf("fontes"); nomes = [f["nome"] for f in fontes]
        for (n,) in q("SELECT nome FROM fonte"):
            if n not in nomes:
                q("DELETE FROM programa WHERE g IN (SELECT id FROM gcanal WHERE fonte=?)", n); q("DELETE FROM gcanal WHERE fonte=?", n); q("DELETE FROM fonte WHERE nome=?", n)
        for f in fontes:
            try: ler_fonte(f); print("guia", f["nome"], "ok", flush=True)
            except Exception as e:
                m = str(e) if isinstance(e, Erro) else "Não consegui baixar ou ler (" + type(e).__name__ + ")."; print("guia", f["nome"], m, flush=True)
                q("INSERT INTO fonte(nome,em,ate,canais,erro) VALUES(?,?,0,0,?) ON CONFLICT(nome) DO UPDATE SET em=excluded.em, erro=excluded.erro", f["nome"], int(time.time()), m)
        q("DELETE FROM programa WHERE fim<?", int(time.time()) - 7200); q("DELETE FROM legenda WHERE em<?", int(time.time()) - 400 * 86400); gravar("guia_em", int(time.time()))
    finally: atualizando.release()
def rotina():
    while True:
        try:
            if time.time() - conf("guia_em", 0) > 12 * 3600: atualizar_guia()
        except Exception as e: print("rotina", type(e).__name__, flush=True)
        time.sleep(300)
def mapa():
    """canal -> (guia, oculto). So preenche quem nao tem guia do provedor, ou quem voce escolheu na mao."""
    agora = int(time.time()); vivos = {g for (g,) in q("SELECT DISTINCT g FROM programa WHERE fim>?", agora)}; ordem = {f["nome"]: i for i, f in enumerate(conf("fontes"))}; por = {}
    for i, f, k in sorted(q("SELECT id,fonte,chave FROM gcanal"), key=lambda x: ordem.get(x[1], 99)):
        if i in vivos: por.setdefault(k, i)
    regras = {k: (o, g) for k, o, g in q("SELECT chave,oculto,guia FROM regra")}; r = {}
    for i, n, k, tem in q("SELECT id,nome,chave,tem FROM canal"):
        o, g = regras.get(k, (0, None))
        r[i] = (None, 1) if o else (g if g in vivos else por.get(k) if not tem else None, 0)
    return r
def guia_tv():
    m = mapa(); usados = sorted({g for g, _ in m.values() if g}); linhas = []
    for i, (g, o) in m.items():
        if g or o: linhas.append("C\t%s\t%s\t%d" % (i, g or "", o))
    limpa = lambda s: re.sub(r"[\t\r\n]+", " ", s or "")
    for g in usados:
        for i, z, t, d in q("SELECT inicio,fim,titulo,descricao FROM programa WHERE g=? AND fim>? AND inicio<? ORDER BY inicio", g, int(time.time()) - 3600, int(time.time()) + 48 * 3600): linhas.append("P\t%s\t%d\t%d\t%s\t%s" % (g, i, z, limpa(t), limpa(d)))
    return gzip.compress("\n".join(linhas + ["FIM"]).encode())

# ================= legendas =================
os_token = {"t": None, "em": 0, "base": OS_API}; achadas = {}
def os_cab(login=False):
    k = conf("os_chave")
    if not k: raise Erro("Falta a chave do OpenSubtitles.")
    c = {"Api-Key": k, "Accept": "application/json"}
    if login and conf("os_usuario") and conf("os_senha"):
        if not os_token["t"] or time.time() - os_token["em"] > 12 * 3600:
            r = json.loads(baixar(OS_API + "/login", c, {"username": conf("os_usuario"), "password": conf("os_senha")}, 1 << 20, 20)); os_token.update(t=r.get("token"), em=time.time())
        if os_token["t"]: c["Authorization"] = "Bearer " + os_token["t"]
    return c
def limpar_titulo(t): return re.sub(r"\s+", " ", re.sub(r"\[[^\]]*\]|\((19|20)\d\d\)|\b(dublado|legendado|dual|4k|uhd|fhd|hd|cam)\b", " ", t, flags=re.I)).strip(" -|")
def procurar_os(p):
    a = {"languages": ",".join(sorted(IDIOMAS[i][0] for i in p["idiomas"]))}
    if p["serie"]:
        a.update(type="episode", season_number=p["t"], episode_number=p["e"]); a.update({"parent_tmdb_id": p["tmdb"]} if p["tmdb"] else {"query": p["titulo"].lower()})
    else:
        a["type"] = "movie"; a.update({"tmdb_id": p["tmdb"]} if p["tmdb"] else {"query": p["titulo"].lower(), **({"year": p["ano"]} if p["ano"] else {})})
    r = json.loads(baixar(OS_API + "/subtitles?" + urllib.parse.urlencode(sorted(a.items())), os_cab(), None, 8 << 20, 20)); l = []
    for x in r.get("data") or []:
        t = x.get("attributes") or {}; f = (t.get("files") or [{}])[0]
        if not f.get("file_id") or len(t.get("files") or []) > 1: continue
        idi = next((i for i, v in IDIOMAS.items() if v[0] == (t.get("language") or "").lower()), None)
        if idi: l.append({"id": "os-%d" % f["file_id"], "fonte": "OpenSubtitles", "idioma": idi, "nome": (t.get("release") or f.get("file_name") or "")[:110], "usos": t.get("download_count") or 0, "auto": bool(t.get("ai_translated") or t.get("machine_translated"))})
    return l
def procurar_sd(p):
    k = conf("sd_chave")
    if not k: raise Erro("Falta a chave do SubDL.")
    a = {"api_key": k, "type": "tv" if p["serie"] else "movie", "languages": ",".join(IDIOMAS[i][1] for i in p["idiomas"]), "subs_per_page": 30, "client": "custom_integration"}
    if p["tmdb"]: a["tmdb_id"] = p["tmdb"]
    else:
        a["film_name"] = p["titulo"]
        if p["ano"] and not p["serie"]: a["year"] = p["ano"]
    if p["serie"]: a.update(season_number=p["t"], episode_number=p["e"])
    r = json.loads(baixar(SD_API + "?" + urllib.parse.urlencode(a), None, None, 8 << 20, 20)); l = []
    for x in r.get("subtitles") or []:
        u = x.get("url") or ""; m = re.fullmatch(r"/subtitle/([0-9A-Za-z_-]+)\.zip", u)
        if not m or p["serie"] and x.get("episode") not in (None, 0, p["e"]): continue
        idi = next((i for i, v in IDIOMAS.items() if v[1] == (x.get("language") or "").upper() or v[1] == (x.get("lang") or "").upper()), None) or next((i for i in p["idiomas"] if (x.get("lang") or "").lower().replace("_", " ") in {"pt-BR": ("brazillian portuguese", "brazilian portuguese"), "pt-PT": ("portuguese",), "en": ("english",)}.get(i, ())), None)
        if idi: l.append({"id": "sd-%s" % m[1] + ("-%de%d" % (p["t"], p["e"]) if p["serie"] else ""), "fonte": "SubDL", "idioma": idi, "nome": (x.get("release_name") or x.get("name") or "")[:110], "usos": 0, "auto": False})
    return l
def procurar(par):
    um = lambda k: (par.get(k) or [""])[0]; num = lambda k: int(um(k)) if um(k).isdigit() else 0
    no_nome = re.search(r"\(((?:19|20)\d\d)\)", um("titulo"))
    p = {"serie": um("tipo") == "2", "titulo": limpar_titulo(um("titulo"))[:150], "ano": num("ano") or int(no_nome[1] if no_nome else 0), "t": num("t"), "e": num("e"), "tmdb": num("tmdb"), "idiomas": [i for i in conf("idiomas") if i in IDIOMAS] or ["pt-BR"]}
    if not p["titulo"] and not p["tmdb"]: raise Erro("Falta o título.")
    l, erros, tem = [], [], 0
    for f, nome, ch in ((procurar_os, "OpenSubtitles", "os_chave"), (procurar_sd, "SubDL", "sd_chave")):
        if not conf(ch): continue
        tem += 1
        try:
            r = f(p)
            if not r and p["tmdb"]: r = f({**p, "tmdb": 0}) if p["titulo"] else r  # o codigo do provedor pode estar errado
            l += r
        except Exception as e: erros.append(nome + ": " + explicar(e))
    if not tem: raise Erro("Nenhuma chave de legenda cadastrada. Abra a página do Pi e cadastre uma.")
    if not l and erros: raise Erro(" ".join(erros), 502)
    l.sort(key=lambda x: (p["idiomas"].index(x["idioma"]), x["auto"], -x["usos"]))
    for x in l: x["idioma_nome"] = IDIOMAS[x["idioma"]][2]
    return {"legendas": l[:40], "avisos": erros}
def explicar(e):
    if isinstance(e, Erro): return str(e)
    if isinstance(e, urllib.error.HTTPError):
        return {401: "chave ou login recusado.", 403: "chave recusada.", 406: "cota de downloads de hoje esgotada.", 429: "pedidos demais; tente em instantes."}.get(e.code, "erro %d no serviço." % e.code)
    return "sem resposta do serviço."
def texto(b):
    for c in ("utf-8-sig", "utf-16" if b[:2] in (b"\xff\xfe", b"\xfe\xff") else "utf-8", "cp1252"):
        try: return b.decode(c)
        except UnicodeDecodeError: pass
    return b.decode("latin-1")
def do_zip(b, ep):
    z = zipfile.ZipFile(io.BytesIO(b)); l = [i for i in z.infolist() if i.filename.lower().endswith(".srt") and i.file_size < 5 << 20]
    if ep and len(l) > 1:
        t, e = ep; l = [i for i in l if re.search(r"(?i)s0*%d[ ._-]*e0*%d(?!\d)|(?<!\d)%d[x.]0*%d(?!\d)" % (t, e, t, e), i.filename)]
    if not l: raise Erro("O pacote não tem legenda SRT deste vídeo. Escolha outra.")
    return z.read(max(l, key=lambda i: i.file_size))
def legenda(i):
    r = q("SELECT texto FROM legenda WHERE id=?", i)
    if r: return r[0][0]
    m = re.fullmatch(r"os-(\d+)", i); s = re.fullmatch(r"sd-([0-9A-Za-z_-]+?)(?:-(\d+)e(\d+))?", i)
    if m:
        u = json.loads(baixar(OS_API + "/download", os_cab(True), {"file_id": int(m[1]), "sub_format": "srt"}, 1 << 20, 20)); 
        if u.get("remaining") is not None: gravar("os_restam", u["remaining"])
        if not u.get("link"): raise Erro(u.get("message") or "O OpenSubtitles não entregou o arquivo.")
        d = baixar(u["link"], None, None, 8 << 20, 30)
    elif s: d = do_zip(baixar(SD_ARQ + "/subtitle/" + s[1] + ".zip", None, None, 20 << 20, 30), (int(s[2]), int(s[3])) if s[2] else None)
    else: raise Erro("Legenda desconhecida.", 404)
    t = texto(d).replace("\r\n", "\n").replace("\r", "\n")
    if "-->" not in t: raise Erro("O arquivo baixado não é uma legenda. Escolha outra.")
    b = t.encode(); q("INSERT OR REPLACE INTO legenda VALUES(?,?,?)", i, b, int(time.time())); return b

# ================= acesso =================
def hsenha(s, sal): return hashlib.pbkdf2_hmac("sha256", s.encode(), sal, 300000)
sessoes = {}; tentativas = {}; par = {"cod": None, "ate": 0, "erros": 0}
def freio(ip):
    n, em = tentativas.get(ip, (0, 0))
    if n >= 8 and time.time() - em < 300: raise Erro("Muitas tentativas. Espere 5 minutos.", 429)
    if n >= 8: tentativas.pop(ip, None)
def errou(ip): n, _ = tentativas.get(ip, (0, 0)); tentativas[ip] = (n + 1, time.time())
def estilo_ok(e):
    p = PADRAO["estilo"]; return {"tamanho": min(6, max(1, int(e.get("tamanho", p["tamanho"])))), "cor": e.get("cor") if e.get("cor") in ("branco", "amarelo", "cinza") else p["cor"], "fundo": e.get("fundo") if e.get("fundo") in ("nenhum", "sombra", "caixa") else p["fundo"], "posicao": min(4, max(0, int(e.get("posicao", p["posicao"]))))}

class Pedido(BaseHTTPRequestHandler):
    server_version = "TitoFlixCasa"; sys_version = ""; timeout = 60
    def log_message(s, *a): pass
    def manda(s, cod, corpo, tipo="application/json; charset=utf-8", cab=()):
        b = corpo if isinstance(corpo, bytes) else json.dumps(corpo, ensure_ascii=False).encode(); s.send_response(cod); s.send_header("Content-Type", tipo); s.send_header("Content-Length", str(len(b)))
        for k, v in (("Cache-Control", "no-store"), ("X-Content-Type-Options", "nosniff"), ("X-Frame-Options", "DENY"), ("Referrer-Policy", "no-referrer"), *cab): s.send_header(k, v)
        s.end_headers(); s.wfile.write(b)
    def corpo(s, lim=4 << 20):
        n = int(s.headers.get("Content-Length") or 0)
        if n > lim: raise Erro("Pedido grande demais.", 413)
        if "application/json" not in (s.headers.get("Content-Type") or ""): raise Erro("Formato inválido.", 415)
        d = s.rfile.read(n)
        if s.headers.get("Content-Encoding") == "gzip": d = gzip.GzipFile(fileobj=io.BytesIO(d)).read(16 << 20)
        v = json.loads(d or b"{}")
        if not isinstance(v, dict): raise Erro("Formato inválido.")
        return v
    def tv(s):
        a = (s.headers.get("Authorization") or "").removeprefix("Bearer "); h = hashlib.sha256(a.encode()).hexdigest(); r = q("SELECT nome FROM tv WHERE token=?", h)
        if not r: raise Erro("TV não pareada.", 401)
        q("UPDATE tv SET visto=? WHERE token=?", int(time.time()), h)
    def dono(s):
        m = re.search(r"(?:^|; )s=([0-9a-f]{64})", s.headers.get("Cookie") or ""); 
        if not m or sessoes.get(m[1], 0) < time.time(): raise Erro("Entre com a senha.", 401)
    def do_GET(s): s.rota("GET")
    def do_POST(s): s.rota("POST")
    def rota(s, met):
        try:
            u = urllib.parse.urlsplit(s.path); c = u.path; ip = s.client_address[0]
            if met == "GET" and c == "/": 
                with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "pagina.html"), "rb") as f: return s.manda(200, f.read(), "text/html; charset=utf-8", (("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; form-action 'none'; frame-ancestors 'none'"),))
            # ---- TV ----
            if met == "POST" and c == "/tv/parear":
                freio(ip); d = s.corpo(); cod = str(d.get("codigo", ""))
                if not par["cod"] or time.time() > par["ate"] or not hmac.compare_digest(cod, par["cod"]):
                    errou(ip); par["erros"] += 1
                    if par["erros"] >= 5: par["cod"] = None
                    raise Erro("Código errado ou vencido. Gere outro na página do Pi.", 403)
                par["cod"] = None; t = secrets.token_hex(32); q("INSERT INTO tv VALUES(?,?,?,?)", hashlib.sha256(t.encode()).hexdigest(), str(d.get("nome") or "TV")[:40], int(time.time()), int(time.time())); return s.manda(200, {"token": t})
            if c.startswith("/tv/"):
                s.tv()
                if met == "POST" and c == "/tv/canais":
                    l = s.corpo().get("canais") or []; agora = int(time.time())
                    with trava:
                        banco.execute("BEGIN")
                        try:
                            banco.executemany("INSERT OR REPLACE INTO canal VALUES(?,?,?,?,?)", [(str(x[0])[:200], str(x[1])[:200], chave(str(x[1])), 1 if x[2] else 0, agora) for x in l[:30000]]); banco.execute("DELETE FROM canal WHERE visto<?", (agora - 7 * 86400,)); banco.execute("COMMIT")
                        except BaseException: banco.execute("ROLLBACK"); raise
                    return s.manda(200, {"ok": 1})
                if c == "/tv/guia": return s.manda(200, guia_tv(), "application/gzip")
                if met == "POST" and c == "/tv/ocultar":
                    d = s.corpo(); k = chave(str(d.get("nome", ""))); q("INSERT INTO regra(chave,oculto) VALUES(?,?) ON CONFLICT(chave) DO UPDATE SET oculto=excluded.oculto", k, 1 if d.get("oculto") else 0); return s.manda(200, {"ok": 1})
                if c == "/tv/estilo":
                    if met == "POST": gravar("estilo", estilo_ok(s.corpo()))
                    return s.manda(200, conf("estilo"))
                if c == "/tv/legendas": return s.manda(200, procurar(urllib.parse.parse_qs(u.query)))
                if c.startswith("/tv/legenda/"):
                    try: return s.manda(200, legenda(c[12:]), "text/plain; charset=utf-8")
                    except (urllib.error.URLError, OSError) as e: raise Erro(explicar(e).capitalize(), 502)
                raise Erro("Não existe.", 404)
            # ---- pagina ----
            if c == "/api/inicio":
                try: s.dono(); ok = True
                except Erro: ok = False
                return s.manda(200, {"tem_senha": conf("senha") is not None, "dentro": ok})
            if met == "POST" and c in ("/api/senha", "/api/entrar"):
                freio(ip); d = str(s.corpo().get("senha", "")); g = conf("senha")
                if c == "/api/senha":
                    if g is not None: s.dono()
                    if len(d) < 8: raise Erro("Use pelo menos 8 caracteres.")
                    sal = secrets.token_bytes(16); gravar("senha", [base64.b64encode(sal).decode(), base64.b64encode(hsenha(d, sal)).decode()]); sessoes.clear()
                elif g is None or not hmac.compare_digest(hsenha(d, base64.b64decode(g[0])), base64.b64decode(g[1])): errou(ip); raise Erro("Senha incorreta.", 403)
                tentativas.pop(ip, None); k = secrets.token_hex(32); sessoes[k] = time.time() + 30 * 86400
                return s.manda(200, {"ok": 1}, cab=(("Set-Cookie", "s=%s; HttpOnly; SameSite=Strict; Path=/; Max-Age=2592000" % k),))
            s.dono()
            if c == "/api/estado":
                m = mapa(); regras = {k: (o, g) for k, o, g in q("SELECT chave,oculto,guia FROM regra")}; gr = {}
                for i, n, k, tem in q("SELECT id,nome,chave,tem FROM canal ORDER BY nome"):
                    x = gr.setdefault(k, {"chave": k, "nome": n, "n": 0, "tem": 0, "guia": m[i][0], "oculto": m[i][1], "manual": (regras.get(k) or (0, None))[1]}); x["n"] += 1; x["tem"] |= tem; x["guia"] = x["guia"] or m[i][0]
                return s.manda(200, {"canais": list(gr.values()), "guias": [{"id": i, "nome": n, "fonte": f} for i, n, f in q("SELECT id,nome,fonte FROM gcanal ORDER BY nome")], "fontes": [{**f, **dict(zip(("em", "ate", "canais", "erro"), (q("SELECT em,ate,canais,erro FROM fonte WHERE nome=?", f["nome"]) or [(0, 0, 0, None)])[0]))} for f in conf("fontes")], "atualizando": atualizando.locked(),
                    "tvs": [{"id": t[:12], "nome": n, "visto": v} for t, n, v in q("SELECT token,nome,visto FROM tv")], "estilo": conf("estilo"), "idiomas": conf("idiomas"), "todos_idiomas": {k: v[2] for k, v in IDIOMAS.items()}, "os": {"chave": bool(conf("os_chave")), "usuario": conf("os_usuario") or "", "restam": conf("os_restam")}, "sd": {"chave": bool(conf("sd_chave"))}, "guardadas": q("SELECT COUNT(*) FROM legenda")[0][0]})
            if met != "POST": raise Erro("Não existe.", 404)
            d = s.corpo()
            if c == "/api/codigo": par.update(cod="%06d" % secrets.randbelow(10**6), ate=time.time() + 600, erros=0); return s.manda(200, {"codigo": par["cod"]})
            elif c == "/api/tirar_tv": q("DELETE FROM tv WHERE substr(token,1,12)=?", str(d.get("id")))
            elif c == "/api/estilo": gravar("estilo", estilo_ok(d))
            elif c == "/api/idiomas":
                l = [i for i in d.get("idiomas", []) if i in IDIOMAS]
                if not l: raise Erro("Escolha pelo menos um idioma.")
                gravar("idiomas", l)
            elif c == "/api/chaves":
                for k in ("os_chave", "os_usuario", "os_senha", "sd_chave"):
                    if k in d: gravar(k, str(d[k]).strip() or None)
                os_token.update(t=None)
            elif c == "/api/testar":
                r = {}; p = {"serie": False, "titulo": "inception", "ano": 2010, "t": 0, "e": 0, "tmdb": 27205, "idiomas": ["pt-BR", "en"]}
                for f, n, k in ((procurar_os, "OpenSubtitles", "os_chave"), (procurar_sd, "SubDL", "sd_chave")):
                    if conf(k):
                        try: r[n] = "funcionando, %d legendas no teste." % len(f(p))
                        except Exception as e: r[n] = explicar(e)
                        if k == "os_chave" and conf("os_usuario") and "funcionando" in r[n]:
                            try: os_token.update(t=None); os_cab(True); r[n] += " Login aceito."
                            except Exception as e: r[n] += " Mas o login falhou: " + explicar(e)
                return s.manda(200, r)
            elif c == "/api/canal":
                g = d.get("guia") or None
                if g and not q("SELECT 1 FROM gcanal WHERE id=?", g): raise Erro("Guia desconhecido.")
                q("INSERT OR REPLACE INTO regra VALUES(?,?,?)", str(d["chave"]), 1 if d.get("oculto") else 0, g)
            elif c == "/api/fontes":
                l = []
                for f in d.get("fontes", [])[:10]:
                    n = re.sub(r"[^\w .-]", "", str(f.get("nome", ""))).strip()[:30]; w = str(f.get("url", "")).strip()
                    if not n or not w.startswith("https://") or n in [x["nome"] for x in l]: raise Erro("Cada fonte precisa de um nome único e um endereço https.")
                    l.append({"nome": n, "url": w})
                gravar("fontes", l); threading.Thread(target=atualizar_guia, daemon=True).start()
            elif c == "/api/atualizar": threading.Thread(target=atualizar_guia, daemon=True).start()
            else: raise Erro("Não existe.", 404)
            s.manda(200, {"ok": 1})
        except Erro as e: s.manda(e.cod, {"erro": str(e)})
        except (BrokenPipeError, ConnectionResetError, TimeoutError): pass
        except (ValueError, KeyError, TypeError, IndexError): s.manda(400, {"erro": "Pedido inválido."})
        except Exception as e: print("erro", type(e).__name__, flush=True); s.manda(500, {"erro": "Falha interna."})

if __name__ == "__main__":
    threading.Thread(target=rotina, daemon=True).start(); print("TitoFlix Casa na porta", PORTA, flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORTA), Pedido).serve_forever()
