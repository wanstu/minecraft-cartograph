"""Build Cartograph's static TrueType UI font from the pinned OFL upstream.
Run with fonttools 4.61.1: python scripts/prepare-cartograph-ui-font.py INPUT.ttf OUTPUT.ttf
The original license is distributed beside the resulting font.
"""
import hashlib
import sys
from pathlib import Path
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

source, target = map(Path, sys.argv[1:])
raw = source.read_bytes()
blob = hashlib.sha1(f"blob {len(raw)}\0".encode() + raw).hexdigest()
if blob != "5371a543be5fc670c7cdee9760c03554ee3e9b8e":
    raise ValueError("Unexpected upstream Noto Sans SC Sans2.004 TrueType blob")
with TTFont(source) as font:
    for name in font["name"].names:
        if name.nameID == 0:
            print("Upstream copyright:", name.toUnicode())
    static = instantiateVariableFont(font, {"wght": 400}, inplace=True, updateFontNames=True)
    # Modified font uses a distinct family name; preserve copyright and licensing.
    for name in static["name"].names:
        replacement = {1: "Cartograph UI", 2: "Regular", 3: "Cartograph UI Regular 1.0", 4: "Cartograph UI Regular", 6: "CartographUI-Regular", 16: "Cartograph UI", 17: "Regular", 21: "Cartograph UI", 22: "Regular"}.get(name.nameID)
        if replacement is not None:
            name.string = replacement.encode(name.getEncoding())
    static.recalcTimestamp = False
    static.save(target)
with TTFont(target) as check:
    assert "glyf" in check and "fvar" not in check and check["OS/2"].usWeightClass == 400
    assert all(ord(c) in check.getBestCmap() for c in "中央车站北部矿区港口Harbor")
    print("Static Regular:", len(check.getBestCmap()), "codepoints", target.stat().st_size, "bytes")
    print("SHA256", hashlib.sha256(target.read_bytes()).hexdigest())
