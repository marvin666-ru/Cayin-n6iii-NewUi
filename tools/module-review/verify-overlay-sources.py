"""Compile/link recovered RRO sources; never sign, install or replace prebuilts."""
from pathlib import Path
import subprocess,json,re,xml.etree.ElementTree as ET,os,zipfile
ROOT=Path(__file__).resolve().parents[2]
AAPT=Path(os.environ.get('ANDROID_SDK_ROOT',Path.home()/'Library/Android/sdk'))/'build-tools/36.0.0/aapt2'
SOURCES=ROOT/'systemui-shade/overlay-sources'
OUTPUT=SOURCES/'build'
EVIDENCE=ROOT/'reviews/2026-12-18-modules/evidence'
OUTPUT.mkdir(parents=True,exist_ok=True)
results=[]
def normalize_table(text):
 return [re.sub(r'(?m)^  type .*\n?','',p).strip() for p in re.split(r'(?m)^    resource ',text)[1:]]
def normalize_xml(text):
 return re.sub(r'\s*\(Raw:.*?\)(?=\n|$)','',re.sub(r' \(line=\d+\)','',text)).strip()
for source in sorted(SOURCES.iterdir()):
 if not (source/'provenance.json').is_file():continue
 info=json.loads((source/'provenance.json').read_text())
 original=ROOT/info['origin_apk']
 dump=subprocess.check_output([str(AAPT),'dump','resources',str(original)],text=True)
 ids=source/'stable-ids.txt'
 ids.write_text('\n'.join(info['package']+':'+n+' = '+i for i,n in re.findall(r'resource (0x[0-9a-fA-F]+) ([\w^.-]+/[\w.]+)',dump))+'\n')
 compiled=OUTPUT/(source.name+'.zip');rebuilt=OUTPUT/(source.name+'.apk')
 c=subprocess.run([str(AAPT),'compile','--dir',str(source/'res'),'-o',str(compiled)],text=True,capture_output=True)
 info['compile_verified']=c.returncode==0
 cmd=[str(AAPT),'link','-I',str(EVIDENCE/'framework-res.apk'),'--manifest',str(source/'AndroidManifest.xml'),'--no-resource-deduping','--no-resource-removal','--stable-ids',str(ids),'--package-id','0x'+info['package_id'],'-o',str(rebuilt),str(compiled)]
 if source.name=='hifi-quick-settings-grid-compact':cmd[4:4]=['-I',str(EVIDENCE/'SystemUI-reference.apk')]
 r=subprocess.run(cmd,text=True,capture_output=True) if not c.returncode else c
 info['link_verified']=r.returncode==0;info['link_error']=r.stderr
 if not r.returncode:
  actual=subprocess.check_output([str(AAPT),'dump','resources',str(rebuilt)],text=True)
  info['resource_table_matches']=normalize_table(dump)==normalize_table(actual)
  diffs=[]
  with zipfile.ZipFile(original) as archive:
   for path in archive.namelist():
    if path.startswith('res/') and path.endswith('.xml'):
     a=subprocess.check_output([str(AAPT),'dump','xmltree','--file',path,str(original)],text=True)
     b=subprocess.check_output([str(AAPT),'dump','xmltree','--file',path,str(rebuilt)],text=True)
     if normalize_xml(a)!=normalize_xml(b):diffs.append(path)
  info['xml_trees_match']=not diffs;info['xml_differences']=diffs
 (source/'provenance.json').write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n')
 results.append(info);print(source.name,'OK' if not r.returncode else r.stderr[:350],info.get('resource_table_matches'),info.get('xml_differences'),flush=True)
(OUTPUT/'verification.json').write_text(json.dumps(results,ensure_ascii=False,indent=2)+'\n')
(SOURCES/'inventory.json').write_text(json.dumps(results,ensure_ascii=False,indent=2)+'\n')
if any(not i.get('link_verified') or not i.get('resource_table_matches') or not i.get('xml_trees_match') for i in results):raise SystemExit(1)
