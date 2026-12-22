"""One-shot public RSS probe from GitHub runner. Only metadata counts in logs."""
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from urllib.parse import urlencode
import json,os,pty,subprocess,threading,time
ROOT=Path(__file__).resolve().parents[1]
JAR=ROOT/'target/rss-fixture-prototype-0.6.0.jar'
OUT=ROOT/'target/live-observation'
OUT.mkdir(parents=True,exist_ok=True)
def cli(cwd,action):
 p=subprocess.run(['java','-jar',str(JAR),'--submission.action='+action],cwd=cwd,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,timeout=140)
 if p.returncode:raise RuntimeError(action+' exit '+str(p.returncode)+' '+p.stderr[-200:])
 return p.stdout
def get(path):
 with urlopen('http://127.0.0.1:18085'+path,timeout=7) as r:return json.load(r)
with TemporaryDirectory(prefix='rss-d073-') as work:
 cli(work,'init');cli(work,'import-self')
 text=cli(work,'sync-live')
 for line in text.splitlines():
  if line.startswith(('LIVE_RSS_SYNC ','LIVE_RSS_COUNTS ')):print(line)
 print(cli(work,'check').strip())
 master,slave=pty.openpty()
 proc=subprocess.Popen(['java','-jar',str(JAR),'--submission.action=view'],cwd=work,stdin=slave,stdout=slave,stderr=slave)
 os.close(slave)
 def discard():
  try:
   while os.read(master,4096):pass
  except OSError:pass
 threading.Thread(target=discard,daemon=True).start()
 try:
  for _ in range(90):
   if proc.poll() is not None:raise RuntimeError('SERVER_EXIT')
   try:sources=get('/api/v1/sources');break
   except Exception:time.sleep(.2)
  else:raise RuntimeError('SERVER_START_TIMEOUT')
  g=get('/api/v1/genres')
  x=get('/api/v1/explore?'+urlencode(dict(genreId='digital-government',catalogVersion=g['catalogVersion'],pageSize=50)))
  found={'realArticleCount':sources['totals']['real'],'selfArticleCount':sources['totals']['selfAuthored'],'sourceStatus':[{'id':s['sourceId'],'state':s['lastOutcome'],'selectable':s['selectable']} for s in sources['sources'] if s['sourceId'].startswith('SRC-')],'currentSRC01':sum(y['sourceId']=='SRC-01' for y in x['current']['items']),'relatedSRC03':sum(y['sourceId']=='SRC-03' for y in x['related']['items']),'limitation':'GitHub hosted network snapshot, not a guaranteed Windows or original-site acceptance'}
  (OUT/'summary.json').write_text(json.dumps(found,ensure_ascii=False,indent=2),encoding='utf8')
  print('D073_LIVE_COUNTS',json.dumps(found,ensure_ascii=False))
  print('D073_LIVE_PARTIAL' if found['realArticleCount'] else 'D073_LIVE_HELD_NETWORK')
 finally:
  if proc.poll() is None:
   os.write(master,b'STOP\n')
   try:proc.wait(timeout=20)
   except subprocess.TimeoutExpired:print('LIVE_STOP_NOT_CONFIRMED')
  os.close(master)
