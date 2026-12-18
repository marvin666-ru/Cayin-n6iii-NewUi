from pathlib import Path
import subprocess,re,json,os,zipfile,xml.etree.ElementTree as ET,hashlib
root=Path(__file__).resolve().parents[2];target=root/'systemui-shade/overlay-sources';sdk=Path.home()/'Library/Android/sdk';aapt=sdk/'build-tools/36.0.0/aapt2';analyzer=sdk/'cmdline-tools/latest/bin/apkanalyzer'
env=dict(os.environ,JAVA_HOME=str(Path.home()/'Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home'),JAVA_TOOL_OPTIONS='-Duser.language=en -Duser.country=US')
reference=root/'reviews/2026-12-18-modules/evidence';fw=json.loads((reference/'framework-resource-names.json').read_text());ui=json.loads((reference/'systemui-resource-names.json').read_text())
ET.register_namespace('android','http://schemas.android.com/apk/res/android')
ENUM_VALUES={'strokeLineCap': {'0': 'butt', '1': 'round', '2': 'square'}, 'strokeLineJoin': {'0': 'miter', '1': 'round', '2': 'bevel'}, 'orientation': {'0': 'horizontal', '1': 'vertical'}, 'ellipsize': {'0': 'none', '1': 'start', '2': 'middle', '3': 'end', '4': 'marquee'}, 'visibility': {'0': 'visible', '1': 'invisible', '2': 'gone'}, 'layout_width': {'-1': 'match_parent', '-2': 'wrap_content'}, 'layout_height': {'-1': 'match_parent', '-2': 'wrap_content'}, 'layout_gravity': {'0x800013': 'start|center_vertical', '0x800015': 'end|center_vertical'}}
entries=[]
for apk in sorted((root/'systemui-shade/ui-bundle/prebuilt/system/product/overlay').glob('*.apk')):
 text=subprocess.check_output([str(aapt),'dump','resources',str(apk)],text=True,env=env)
 own={i.lower():n for i,n in re.findall(r'resource (0x[0-9a-fA-F]+) ([\w^.-]+/[\w.]+)',text)}
 folder=target/apk.stem;folder.mkdir(parents=True,exist_ok=True);unknown=set()
 def ref(i,prefix='@',name_only=False):
  i=i.lower()
  if i in ['0x00000000','0x0']:return '@null'
  if i in own:
   full=own[i];return full.split('/',1)[1] if name_only else prefix+full
  if i in fw:
   full=fw[i].replace('^attr-private/','attr/');return '*android:'+full.split('/',1)[1] if name_only else prefix+'*android:'+full
  if i in ui:
   full=ui[i];return '*com.android.systemui:'+full.split('/',1)[1] if name_only else prefix+'*com.android.systemui:'+full
  unknown.add(i);return prefix+i
 def refs(s):return re.sub(r'([@?])(?:ref/)?(0x[0-9a-fA-F]+)',lambda m:ref(m[2],m[1]),s)
 def xml(path):
  decoded=ET.fromstring(refs(subprocess.check_output([str(analyzer),'resources','xml','--file',path,str(apk)],text=True,env=env,stderr=subprocess.PIPE)))
  for node in decoded.iter():
   for attribute,value in list(node.attrib.items()):
    short=attribute.split('}')[-1]
    if value in ENUM_VALUES.get(short,{}):node.set(attribute,ENUM_VALUES[short][value])
  ET.indent(decoded)
  return ET.tostring(decoded,encoding='unicode')
 manifest=ET.fromstring(xml('AndroidManifest.xml'))
 for k in ['{http://schemas.android.com/apk/res/android}compileSdkVersion','{http://schemas.android.com/apk/res/android}compileSdkVersionCodename','platformBuildVersionCode','platformBuildVersionName']:manifest.attrib.pop(k,None)
 ET.indent(manifest);(folder/'AndroidManifest.xml').write_bytes(ET.tostring(manifest,encoding='utf-8',xml_declaration=True))
 with zipfile.ZipFile(apk) as z:
  for name in z.namelist():
   if not name.startswith('res/') or name.endswith('/'):continue
   out=folder/name;out.parent.mkdir(parents=True,exist_ok=True)
   if name.endswith('.xml'):out.write_text(xml(name))
   else:out.write_bytes(z.read(name))
 values={};parts=re.split(r'(?m)^    resource ',text)[1:]
 for block in parts:
  first,*lines=block.splitlines();resource=re.match(r'0x[0-9a-fA-F]+ (\w+)/([\w.]+)',first)
  if not resource:continue
  kind,name=resource.groups();current=None
  for line in lines:
   c=re.match(r'^      \(([^)]*)\) (.*)$',line)
   if c:
    config,value=c.groups();current=None
    if value.startswith('(file)'):continue
    key='values'+('-'+config if config else '');tree=values.setdefault(key,ET.Element('resources'))
    if kind=='style':
     parent=re.search(r'parent=(0x[0-9a-fA-F]+)',value);attrs={'name':name}
     if parent and int(parent[1],16):attrs['parent']=ref(parent[1])
     current=ET.SubElement(tree,'style',attrs)
    elif kind in ['string','dimen','integer','color','bool','id']:
     node=ET.SubElement(tree,kind if kind!='id' else 'item',{'name':name,**({'type':'id'} if kind=='id' else {})})
     if kind=='string':node.text=json.loads(value) if value.startswith('"') else refs(value)
     elif kind!='id':node.text=refs(value)
    else:unknown.add('TYPE:'+kind)
   elif current is not None:
    item=re.match(r'^        (0x[0-9a-fA-F]+)=(.*)$',line)
    if item:ET.SubElement(current,'item',{'name':ref(item[1],name_only=True)}).text=refs(item[2])
 for key,tree in values.items():
  ET.indent(tree);p=folder/'res'/key/'recovered.xml';p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(ET.tostring(tree,encoding='utf-8',xml_declaration=True))
 info={'origin_apk':str(apk.relative_to(root)),'sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'package':manifest.get('package'),'resource_count':len(own),'recovered_from_binary':True,'unresolved':sorted(unknown),'package_id':next(iter(own),'0x7f')[2:4]}
 (folder/'provenance.json').write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n');entries.append(info);print(apk.name,'resources',len(own),'unresolved',unknown,flush=True)
(target/'inventory.json').write_text(json.dumps(entries,ensure_ascii=False,indent=2)+'\n')
