"""Full loopback HTTP response p95 over synthetic 1008-row H2; NOT exact N06 10x100 layout."""
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
import json,os,pty,subprocess,threading,time
ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'target/ci-tests/load'
JAR=ROOT/'target/rss-fixture-prototype-0.6.0.jar'
assert JAR.is_file() and (WORK/'live-data/live.mv.db').is_file() and (WORK/'submission-data/books.mv.db').is_file()
master,slave=pty.openpty()
proc=subprocess.Popen(['java','-jar',str(JAR),'--submission.action=view'],cwd=WORK,stdin=slave,stdout=slave,stderr=slave)
os.close(slave)
def collect():
 try:
  while os.read(master,4096):pass
 except OSError:pass
threading.Thread(target=collect,daemon=True).start()
def request(path):
 t=time.perf_counter_ns()
 with urlopen('http://127.0.0.1:18085'+path,timeout=10) as r:
  body=r.read();assert r.status==200
  out=json.loads(body)
 return (time.perf_counter_ns()-t)/1e6,out
try:
 for _ in range(100):
  if proc.poll() is not None:raise RuntimeError('SERVER_EXIT')
  try:
   _,sources=request('/api/v1/sources');break
  except Exception:time.sleep(.2)
 else:raise RuntimeError('SERVER_START_TIMEOUT')
 assert sources['totals']['real']==900 and sources['totals']['selfAuthored']==108
 _,genres=request('/api/v1/genres')
 paths={
 'sources':'/api/v1/sources',
 'articles':'/api/v1/articles?'+urlencode(dict(sourceId='SRC-01',catalogVersion=sources['catalogVersion'],pageSize=50)),
 'explore':'/api/v1/explore?'+urlencode(dict(genreId='digital-government',catalogVersion=genres['catalogVersion'],pageSize=50))
 }
 report={'kind':'synthetic 108 self plus 900 real-like H2','measurement':'2 warmups then 20 full HTTP 200 response bodies, p95=19th','environment':'GitHub Ubuntu 24.04 Java21','limitations':['Only six source IDs, not formally required ten sources by 100','No live RSS used'],'paths':{}}
 for name,path in paths.items():
  for _ in range(2):request(path)
  vals=[]
  for _ in range(20):
   ms,body=request(path);vals.append(ms)
   assert body.get('catalogVersion')
  p95=sorted(vals)[18]
  assert p95<=2000,'HTTP_P95_EXCEEDED '+name
  report['paths'][name]={'p95_ms':round(p95,3),'max_ms':round(max(vals),3),'http_200':20}
  print('D072_HTTP_P95',name,round(p95,3),'ms')
 (ROOT/'target/http-load-evidence.json').write_text(json.dumps(report,indent=2),encoding='utf8')
 print('D072_HTTP_3_ENDPOINTS_PASS')
finally:
 if proc.poll() is None:
  os.write(master,b'STOP\n')
  try:proc.wait(timeout=20)
  except subprocess.TimeoutExpired:print('D072_GRACEFUL_EXIT_UNKNOWN')
 os.close(master)
