#!/usr/bin/env python3
"""Check EN/RU resource coverage and run UiText contracts on the host JVM.
The small Android test double does not replace Android resource/device testing.
All generated files stay under this project's ignored reviews/ directory.
"""
from pathlib import Path
import json
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "reviews/2026-12-18-localization/host-test"
SOURCE = ROOT / "app/player-ui/src/main/java/dev/hificontrol/n6launcher"
RES = ROOT / "app/player-ui/src/main/res"


def resources(locale):
    result = {}
    for item in ET.parse(RES / locale / "ui_strings.xml").getroot():
        value = item.text or ""
        if value.startswith('"') and value.endswith('"'):
            value = json.loads(value.replace("\\'", "'"))
        result[item.attrib["name"]] = value
    return result


en, ru = resources("values"), resources("values-ru")
assert en.keys() == ru.keys(), "Missing translation"
fmt = re.compile(r"%(?:\d+\$)?[-+# 0,(]*\d*(?:\.\d+)?[a-zA-Z%]")
for key in en:
    assert fmt.findall(en[key]) == fmt.findall(ru[key]), key
for locale in ["values", "values-ru"]:
    plurals = ET.parse(RES / locale / "plurals.xml").getroot()
    assert {p.attrib["name"] for p in plurals} == {"hifi_track_count", "hifi_file_count"}
    for plural in plurals:
        assert any(x.attrib["quantity"] == "other" for x in plural), plural.attrib

texts = "\n".join(p.read_text() for folder in [SOURCE, ROOT / "app/src/main/java"]
                  for p in folder.rglob("*") if p.suffix in {".java", ".kt"})
used = set(re.findall(r"R\.string\.(hifi_\w+)", texts))
product_en = {x.attrib["name"] for x in ET.parse(ROOT / "app/src/product/res/values/strings.xml").getroot()
              if x.attrib.get("name", "").startswith("hifi_")}
product_ru = {x.attrib["name"] for x in ET.parse(ROOT / "app/src/product/res/values-ru/strings.xml").getroot()
              if x.attrib.get("name", "").startswith("hifi_")}
assert product_en == product_ru, "Missing overview translation"
assert used == en.keys() | product_en, {"missing": sorted(used - en.keys() - product_en),
                                      "unused": sorted((en.keys() | product_en) - used)}
assert "getBooleanExtra(\"output_remote\", false)" in texts
assert not re.search(r"hifi_this_player_\w+\)\.equals\(selectedOutputName\)", texts)
assert "UiText.initialize(this)" in (ROOT / "app/src/main/java/app/lawnchair/LawnchairApp.kt").read_text()

OUT.mkdir(parents=True, exist_ok=True)
def write(name, value):
    target = OUT / name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(value, encoding="utf-8")

keys = sorted(en)
ids = {key: number + 1 for number, key in enumerate(keys)}
write("dev/hificontrol/n6launcher/R.java",
      "package dev.hificontrol.n6launcher; public final class R { public static final class string {"
      + "".join("public static final int " + k + "=" + str(ids[k]) + ";" for k in keys)
      + "} public static final class plurals {public static final int hifi_track_count=1,hifi_file_count=2;}}")
write("android/content/res/Resources.java", """
package android.content.res;
public class Resources {
    public String getQuantityString(int id, int count, Object... args) {
        throw new UnsupportedOperationException("Host fixture does not emulate Android CLDR");
    }
}
""")
write("android/app/Application.java", """
package android.app;
import java.util.Map;
public class Application {
    public Map<Integer,String> strings;
    public String getString(int id) { return strings.get(id); }
    public String getString(int id, Object... args) { return String.format(java.util.Locale.getDefault(), strings.get(id), args); }
    public android.content.res.Resources getResources() {
        return new android.content.res.Resources();
    }
}
""")
fixture_keys = sorted(set(re.findall(r"R\.string\.(hifi_\w+)", (SOURCE / "UiText.java").read_text())) | {"hifi_menu_122f71", "hifi_volume_fraction", "hifi_folder_contents_573729"})

def map_literal(values):
    return "java.util.Map.ofEntries(" + ",".join(
        "java.util.Map.entry(" + str(ids[k]) + "," + json.dumps(values[k], ensure_ascii=True) + ")"
        for k in fixture_keys) + ")"

test = """
package dev.hificontrol.n6launcher;
import android.app.Application;
public class LocalizationContract {
    static void eq(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    public static void main(String[] args) {
        Application app = new Application();
        app.strings = @EN@;
        UiText.initialize(app);
        eq("Menu", UiText.get(R.string.hifi_menu_122f71));
        eq("3 / 100", UiText.format(R.string.hifi_volume_fraction, 3, 100));
        eq("Folder contents · 17", UiText.format(R.string.hifi_folder_contents_573729, 17));
        eq("FLAC · 24 bit / 96 kHz · 2400 kbps",
           UiText.qualityLabel("FLAC · 24 бит / 96 кГц · 2400 кбит/с"));
        eq("File format unknown", UiText.qualityLabel("Формат файла не определён"));
        eq("No file selected", UiText.qualityLabel("Файл не выбран"));
        eq("Unknown artist", UiText.metadataLabel("Неизвестный исполнитель"));
        eq("Unknown album", UiText.metadataLabel("Неизвестный альбом"));
        eq("My Track", UiText.metadataLabel("My Track"));
        eq(null, UiText.qualityLabel(null));
        app.strings = @RU@;
        eq("Меню", UiText.get(R.string.hifi_menu_122f71));
        eq("3 / 100", UiText.format(R.string.hifi_volume_fraction, 3, 100));
        eq("Содержимое папки · 17", UiText.format(R.string.hifi_folder_contents_573729, 17));
        eq("FLAC · 24 бит / 96 кГц · 2400 кбит/с",
           UiText.qualityLabel("FLAC · 24 bit / 96 kHz · 2400 kbps"));
        eq("Формат файла не определён", UiText.qualityLabel("File format unknown"));
        eq("Файл не выбран", UiText.qualityLabel("No file selected"));
        eq("Неизвестный исполнитель", UiText.metadataLabel("Неизвестный исполнитель"));
        System.out.println("PASS: EN/RU locale reads, cached quality units, empty-state labels and unchanged metadata");
    }
}
""".replace("@EN@", map_literal(en)).replace("@RU@", map_literal(ru))
write("dev/hificontrol/n6launcher/LocalizationContract.java", test)
classes = OUT / "classes"
classes.mkdir(exist_ok=True)
java_sources = [str(p) for p in OUT.rglob("*.java")] + [str(SOURCE / "UiText.java")]
subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(classes), *java_sources], check=True, timeout=30)
subprocess.run(["java", "-cp", str(classes), "dev.hificontrol.n6launcher.LocalizationContract"], check=True, timeout=30)
report = {"resource_pairs": len(en), "format_placeholders_match": True,
          "unused_ui_strings": [], "output_routing_uses_boolean": True,
          "host_contracts": "passed", "device_test": False,
          "limits": "Host Application double; Android CLDR and UI recreation need device/emulator checks."}
(OUT.parent / "host-checks.json").write_text(json.dumps(report, indent=2) + "\n")
print(json.dumps(report))
