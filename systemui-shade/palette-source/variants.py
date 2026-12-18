"""Prepare the color variants while reusing SystemUI's shape and icon resources."""

from pathlib import Path
import shutil
import sys

SCHEMES = {
    "sapphire": {
        "palette": ["#ff14283b", "#ff081423", "#ffe0f2ff", "#ff86c5ef", "#ff71b7e6",
                    "#ffe0eff9", "#ffc1ddf0", "#ff98c6e2"],
        "systemui": ["#ff081423", "#ff9bafbe", "#ff86c5ef", "#ff244b6b"],
    },
    "silver": {
        "palette": ["#ff34434e", "#ff17252f", "#fff0f4f6", "#ffc1d0da", "#ffabc0ce",
                    "#fff3f6f8", "#ffdce3e8", "#ffc1cfd8"],
        "systemui": ["#ff17252f", "#ffb9c9d2", "#ffdce3e8", "#ff334f63"],
    },
}

source, output = map(Path, sys.argv[1:])
for scheme, overlays in SCHEMES.items():
    for name, colors in overlays.items():
        target = output / f"{name}.{scheme}"
        shutil.copytree(source / name, target)
        manifest = target / "AndroidManifest.xml"
        package = f'dev.hificontrol.n6iii.{name}'
        manifest.write_text(manifest.read_text().replace(f'package="{package}"', f'package="{package}.{scheme}"'))
        mapping = target / "res/xml/overlays.xml"
        lines = mapping.read_text().splitlines()
        color_values = iter(colors)
        mapping.write_text("\n".join(
            line.split('value="', 1)[0] + f'value="{next(color_values)}" />'
            if 'value="#' in line else line
            for line in lines
        ) + "\n")
