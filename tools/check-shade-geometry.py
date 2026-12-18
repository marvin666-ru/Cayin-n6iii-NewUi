#!/usr/bin/env python3
"""Host regression checks for shade layout geometry. Does not emulate SystemUI animations."""
from pathlib import Path
import subprocess
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'reviews/2026-12-18-shade-motion/host'
OUT.mkdir(parents=True, exist_ok=True)
files = {
 'android/view/ViewParent.java': 'package android.view; public interface ViewParent {}',
 'android/view/View.java': '''package android.view;
 public class View implements ViewParent {
  public int top, height, scroll; public float translation; public ViewParent parent;
  public int getTop(){return top;} public int getHeight(){return height;}
  public int getScrollY(){return scroll;} public ViewParent getParent(){return parent;}
 }''',
}
for name, text in files.items():
 p = OUT / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
classes = OUT / 'classes'; classes.mkdir(exist_ok=True)
sources = [str(OUT / n) for n in files] + [str(ROOT / 'systemui-shade/hook-probe/src/dev/hificontrol/n6iii/shadeprobe/ShadeGeometry.java'), str(ROOT / 'tools/tests/ShadeGeometryContracts.java')]
subprocess.run(['javac', '-d', str(classes), *sources], check=True, timeout=30)
subprocess.run(['java', '-cp', str(classes), 'dev.hificontrol.n6iii.shadeprobe.ShadeGeometryContracts'], check=True, timeout=30)
