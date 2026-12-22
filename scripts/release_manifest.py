from pathlib import Path
import hashlib,subprocess
ROOT=Path(__file__).resolve().parents[1]
tracked=subprocess.check_output(['git','ls-files','--cached','-z'],cwd=ROOT).split(b'\0')
files={Path(x.decode('utf8')) for x in tracked if x}
files.update(p.relative_to(ROOT) for p in (ROOT/'docs'/'third-party').rglob('*') if p.is_file())
files.add(Path('docs/THIRD-PARTY-NOTICES.md'))
files=sorted(files,key=lambda p:p.as_posix())
assert sum(str(p).startswith('docs/third-party/') for p in files)>=60,'THIRD_PARTY_NOTICES_MISSING'
assert Path('app/rss-reader.jar') in files and Path('docs/THIRD-PARTY-NOTICES.md') in files
lines=[]
for rel in files:
 if rel.as_posix()=='MANIFEST.sha256':continue
 p=ROOT/rel;assert p.is_file() and not p.is_symlink()
 lines.append(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+rel.as_posix())
(ROOT/'MANIFEST.sha256').write_text('\n'.join(lines)+'\n',encoding='utf8')
print('MANIFEST_ENTRIES',len(lines))
