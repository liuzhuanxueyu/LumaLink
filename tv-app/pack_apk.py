#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把 aapt2 link 产出的 base-unsigned.apk 重新打成干净的标准 zip：
  · 所有条目名统一为正斜杠（aapt2 在 Windows 上把 assets 的本地文件头写成了反斜杠，会导致 AssetManager 找不到资源）
  · 追加 classes.dex
  · 追加 assets/ 目录下的全部文件（网页端 index.html、qr.js 等）
用法：python pack_apk.py <base-unsigned.apk> <classes.dex> <assets 目录> <输出 apk>
"""
import os
import sys
import zipfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

FIXED_DATE = (2026, 1, 1, 0, 0, 0)


def add(zout, name, data, compress_type, external_attr=0o644 << 16):
    zi = ZipInfo(name, date_time=FIXED_DATE)
    zi.compress_type = compress_type
    zi.external_attr = external_attr
    zi.create_system = 0
    if not name.isascii():
        zi.flag_bits |= 0x800
    zout.writestr(zi, data, compress_type=compress_type, compresslevel=9)


def main():
    if len(sys.argv) != 5:
        sys.stderr.write(__doc__)
        return 2
    base, dex, assets_dir, out = sys.argv[1:5]
    if os.path.exists(out):
        os.remove(out)
    count = 0
    with ZipFile(base) as zin, ZipFile(out, "w", ZIP_DEFLATED, compresslevel=9) as zout:
        for info in zin.infolist():
            name = info.filename.replace("\\", "/")
            if name.endswith("/"):
                continue
            if name == "classes.dex" or name.startswith("assets/"):
                continue
            data = zin.read(info)
            # resources.arsc 必须不压缩（Android 11+ 强制），保持 aapt2 的原始压缩方式
            ctype = info.compress_type
            zi = ZipInfo(name, date_time=FIXED_DATE)
            zi.compress_type = ctype
            zi.external_attr = 0
            zi.create_system = 0
            if not name.isascii():
                zi.flag_bits |= 0x800
            zout.writestr(zi, data, compress_type=ctype, compresslevel=9)
            count += 1
            print("  keep  %-40s %8d bytes %s" % (name, len(data), "stored" if ctype == 0 else "deflated"))
        with open(dex, "rb") as f:
            dx = f.read()
        add(zout, "classes.dex", dx, ZIP_DEFLATED)
        print("  add   %-40s %8d bytes" % ("classes.dex", len(dx)))
        assets_dir = os.path.abspath(assets_dir)
        for root, dirs, files in os.walk(assets_dir):
            dirs.sort()
            for fn in sorted(files):
                full = os.path.join(root, fn)
                rel = os.path.relpath(full, assets_dir).replace("\\", "/")
                arc = "assets/" + rel
                with open(full, "rb") as f:
                    blob = f.read()
                add(zout, arc, blob, ZIP_DEFLATED)
                print("  add   %-40s %8d bytes" % (arc, len(blob)))
        # 末尾放一个空目录条目没必要；直接结束
    print("packed %s (%d entries from base)" % (out, count))
    return 0


if __name__ == "__main__":
    sys.exit(main())