#!/usr/bin/env python3
"""Host regression checks for shade layout geometry. Does not emulate SystemUI animations."""
from pathlib import Path
import subprocess
ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'reviews/2026-12-18-shade-motion/host'
OUT.mkdir(parents=True, exist_ok=True)
classes = OUT / 'classes'; classes.mkdir(exist_ok=True)
sources = [str(ROOT / 'systemui-shade/hook-probe/src/dev/hificontrol/n6iii/shadeprobe/ShadeGeometry.java'), str(ROOT / 'tools/tests/ShadeGeometryContracts.java')]
subprocess.run(['javac', '-d', str(classes), *sources], check=True, timeout=30)
subprocess.run(['java', '-cp', str(classes), 'dev.hificontrol.n6iii.shadeprobe.ShadeGeometryContracts'], check=True, timeout=30)
