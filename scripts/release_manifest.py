from pathlib import Path
import hashlib,subprocess
ROOT=Path(__file__).resolve().parents[1]
tracked=subprocess.check_output(['git','ls-files','--cached','--others','--exclude-standard','-z'],cwd=ROOT).split(b'\0')
files=sorted({Path(x.decode('utf8')) for x in tracked if x},key=lambda p:p.as_posix())
assert Path('app/rss-reader.jar') in files and Path('docs/THIRD-PARTY-NOTICES.md') in files
lines=[]
for rel in files:
 if rel.as_posix()=='MANIFEST.sha256':continue
 p=ROOT/rel;assert p.is_file() and not p.is_symlink()
 lines.append(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+rel.as_posix())
(ROOT/'MANIFEST.sha256').write_text('\n'.join(lines)+'\n',encoding='utf8')
print('MANIFEST_ENTRIES',len(lines))
