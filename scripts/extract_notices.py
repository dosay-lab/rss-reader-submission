from pathlib import Path
import hashlib,io,re,zipfile
ROOT=Path(__file__).resolve().parents[1]; JAR=ROOT/'app'/'rss-reader.jar'; DEST=ROOT/'docs'/'third-party'
REGEX=re.compile(r'^META-INF/(LICENSE|NOTICE|COPYING)(\.[A-Za-z0-9_-]+)?$',re.I)
assert JAR.is_file(),'JAR_MISSING'
DEST.mkdir(parents=True,exist_ok=True)
lines=['# Bundled third-party notices','','Extracted from the runtime dependencies. This is not a complete legal-compliance certification.','']
with zipfile.ZipFile(JAR) as outer:
 deps=sorted((x for x in outer.infolist() if re.fullmatch(r'BOOT-INF/lib/[^/]+\.jar',x.filename)),key=lambda x:x.filename)
 assert 30<=len(deps)<=80
 count=0
 for d in deps:
  data=outer.read(d);assert len(data)<20_000_000
  with zipfile.ZipFile(io.BytesIO(data)) as inner:
   for x in sorted((x for x in inner.infolist() if REGEX.fullmatch(x.filename) and x.file_size<=1_000_000),key=lambda x:x.filename):
    body=inner.read(x);name=x.filename.split('/')[-1];dep=d.filename.split('/')[-1]
    dest=DEST/dep.removesuffix('.jar')/name;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(body)
    count+=1;lines.append('- '+dep+'/'+name+' SHA-256 '+hashlib.sha256(body).hexdigest())
lines.append('');lines.append(f'Extracted {count} notices from {len(deps)} dependencies.')
(ROOT/'docs'/'THIRD-PARTY-NOTICES.md').write_text('\n'.join(lines)+'\n',encoding='utf8')
print('THIRD_PARTY_NOTICE_COUNT',count)
