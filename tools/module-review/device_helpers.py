import subprocess,time,xml.etree.ElementTree as ET,json
from pathlib import Path
D=Path(__file__).resolve().parents[2]/'reviews/2026-12-18-modules/device-check';D.mkdir(parents=True,exist_ok=True)
def adb(*a):return subprocess.run(['adb','-d',*map(str,a)],check=True,capture_output=True).stdout
def shell(*a):return adb('shell',*a)
def guard():assert shell('getprop','ro.product.model').decode().strip()=='N6iii'
def tap(x,y):shell('input','tap',x,y)
def swipe(x,y,x2,y2,ms=500):shell('input','swipe',x,y,x2,y2,ms)
def capture(name):
 time.sleep(.5);shell('uiautomator','dump','/sdcard/hifi-visual-ui.xml');xml=adb('exec-out','cat','/sdcard/hifi-visual-ui.xml');(D/(name+'.xml')).write_bytes(xml);(D/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))
 return [(n.get('text') or n.get('content-desc'),n.get('bounds')) for n in ET.fromstring(xml).iter('node') if n.get('text') or n.get('content-desc')]
