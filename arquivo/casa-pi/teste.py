import json,os,sys,threading,time,zipfile,io,gzip,tempfile,urllib.request as R,urllib.error,http.server
srt="1\r\n00:00:01,000 --> 00:01:20,000\r\nOlá, coração\r\n"
log=[]
class M(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a):pass
    def j(s,d,c=200):
        b=d if isinstance(d,bytes) else json.dumps(d).encode(); s.send_response(c); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def do_GET(s):
        log.append((s.path,dict(s.headers)))
        if s.path.startswith('/os/subtitles'):
            if s.headers['Api-Key']!='boa': return s.j({},401)
            if 'tmdb_id=666' in s.path: return s.j({'data':[]})
            return s.j({'data':[{'attributes':{'language':'en','download_count':900,'release':'Film.EN','files':[{'file_id':1}]}},{'attributes':{'language':'pt-br','download_count':50,'release':'Film.PTBR','files':[{'file_id':2}]}}]})
        if s.path=='/arq/2': return s.j(srt.encode('cp1252'))
        if s.path.startswith('/sd?'): return s.j({'status':True,'subtitles':[{'release_name':'Pacote S01','lang':'brazillian portuguese','language':'BR_PT','url':'/subtitle/11-22.zip','season':1,'episode':None}]})
        if s.path=='/sdarq/subtitle/11-22.zip':
            b=io.BytesIO(); z=zipfile.ZipFile(b,'w'); z.writestr('S.S01E01.srt',srt.replace('Olá','UM')); z.writestr('S.S01E02.srt',srt.replace('Olá','DOIS')); z.close(); return s.j(b.getvalue())
        s.j({},404)
    def do_POST(s):
        d=json.loads(s.rfile.read(int(s.headers['Content-Length']))); log.append((s.path,d))
        s.j({'token':'jwt'} if 'login' in s.path else {'link':base+'/arq/%d'%d['file_id'],'remaining':17})
m=http.server.ThreadingHTTPServer(('127.0.0.1',0),M); base='http://127.0.0.1:%d'%m.server_port; threading.Thread(target=m.serve_forever,daemon=True).start()
os.environ.update(DADOS=tempfile.mkdtemp(),PORTA='8799',OS_API=base+'/os',SD_API=base+'/sd',SD_ARQ=base+'/sdarq'); sys.path.insert(0,'app'); import servidor as S
threading.Thread(target=http.server.ThreadingHTTPServer(('127.0.0.1',8799),S.Pedido).serve_forever,daemon=True).start()
ck='';tk=''
def p(c,d=None,tv=False,cru=False):
    global ck
    h={'Content-Type':'application/json'}; h.update({'Authorization':'Bearer '+tk} if tv else {'Cookie':ck})
    try: r=R.urlopen(R.Request('http://127.0.0.1:8799'+c,data=None if d is None else json.dumps(d).encode(),headers=h))
    except urllib.error.HTTPError as e: return e.code,json.loads(e.read())
    if r.headers.get('Set-Cookie'): ck=r.headers['Set-Cookie'].split(';')[0]
    b=r.read(); return r.status,b if cru else json.loads(b)
def ok(n,c): print('ok  ' if c else 'FALHOU',n); assert c,n
k=S.chave
ok('nomes iguais',k('Discovery World FHD')==k('DISCOVERY WORLD HD [H265]')==k('Discovery World')==k('BR: Discovery World 4K'))
ok('nomes diferentes',k('HBO')!=k('HBO 2') and k('Discovery HD')!=k('Discovery World') and k('ESPN')!=k('ESPN 4') and k('HBO+')!=k('HBO') and k('Canal Brasil')=='brasil'==k('Canal Brasil HD'))
ok('fuso',S.hora('20261226191200 -0300')==1798323120)
ok('sem senha nao entra',p('/api/estado')[0]==401); ok('senha curta',p('/api/senha',{'senha':'123'})[0]==400); ok('cria senha',p('/api/senha',{'senha':'segredo-bom'})[0]==200); s0=ck; ck=''; ok('nao troca senha sem entrar',p('/api/senha',{'senha':'outra-senha'})[0]==401)
ok('senha errada',p('/api/entrar',{'senha':'x'})[0]==403); ok('entra',p('/api/entrar',{'senha':'segredo-bom'})[0]==200)
ok('tv sem par',p('/tv/guia',tv=True)[0]==401); cod=p('/api/codigo',{})[1]['codigo']; ok('codigo errado',p('/tv/parear',{'codigo':'abc'})[0]==403); r=p('/tv/parear',{'codigo':cod,'nome':'Sala'}); tk=r[1]['token']; ok('codigo so uma vez',p('/tv/parear',{'codigo':cod})[0]==403)
S.atualizar_guia(); f=p('/api/estado')[1]['fontes']; print([(x['nome'],x['canais'],x['erro']) for x in f]); ok('fontes reais',all(x['canais']>100 for x in f))
p('/tv/canais',{'canais':[['1','Discovery World FHD',1],['2','Adult Swim [HD]',0],['3','Discovery World SD',1],['4','Canal Inventado',0],['5','ESPN 4K',0]]},tv=True)
def g(): 
    t=gzip.decompress(p('/tv/guia',tv=True,cru=True)[1]).decode().split('\n'); assert t[-1]=='FIM'; return {l.split('\t')[1]:l.split('\t')[2:] for l in t if l[0]=='C'},[l for l in t if l[0]=='P']
c,pr=g(); print(c,len(pr)); ok('so preenche quem falta',set(c)=={'2','5'} and pr and all(len(x.split('\t'))==6 for x in pr))
p('/tv/ocultar',{'nome':'Discovery World HD','oculto':True},tv=True); c,_=g(); ok('oculta todas as versoes',c['1']==['','1'] and c['3']==['','1'])
ok('guia manual',p('/api/canal',{'chave':k('Canal Inventado'),'guia':'Claro:AXN'})[0]==200 and g()[0]['4'][0]=='Claro:AXN'); ok('guia inexistente',p('/api/canal',{'chave':'x','guia':'nada'})[0]==400)
ok('sem chave explica','Nenhuma chave' in p('/tv/legendas?tipo=1&titulo=x',tv=True)[1]['erro'])
p('/api/chaves',{'os_chave':'ruim'}); ok('chave ruim','recusado' in p('/tv/legendas?tipo=1&titulo=x',tv=True)[1]['erro']); p('/api/chaves',{'os_chave':'boa','os_usuario':'u','os_senha':'s','sd_chave':'k'}); e=json.dumps(p('/api/estado')[1]); ok('chaves nao voltam','boa' not in e and '"s"' not in e)
r=p('/tv/legendas?tipo=1&titulo=Filme+%5BL%5D+(2018)&ano=2018&tmdb=666',tv=True)[1]['legendas']; print([(x['id'],x['idioma']) for x in r]); ok('portugues primeiro, tmdb errado cai no titulo',r[0]['idioma']=='pt-BR' and r[-1]['idioma']=='en' and any('query=filme&' in a[0] for a in log))
t=p('/tv/legenda/os-2',tv=True,cru=True)[1].decode(); ok('acento e quebra de linha','Olá, coração' in t and '\r' not in t); n=len(log); p('/tv/legenda/os-2',tv=True,cru=True); ok('segunda vez vem do Pi',len(log)==n)
ok('episodio certo do pacote','DOIS' in p('/tv/legenda/sd-11-22-1e2',tv=True,cru=True)[1].decode()); ok('sem travessia',p('/tv/legenda/..%2f..%2fetc',tv=True)[0]==404)
ok('estilo',p('/tv/estilo',{'tamanho':99,'cor':'<x>'},tv=True)[1]=={'tamanho':6,'cor':'branco','fundo':'sombra','posicao':1}); ok('fonte http recusada',p('/api/fontes',{'fontes':[{'nome':'a','url':'http://x'}]})[0]==400)
ck=''; [p('/api/entrar',{'senha':'x'}) for _ in range(9)]; ok('freio',p('/api/entrar',{'senha':'segredo-bom'})[0]==429); print('TUDO OK')
