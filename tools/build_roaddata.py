#!/usr/bin/env python3
"""把 OSM 檔（.pbf/.osm）轉成 App 用的瓦片式道路檔 roads.bin。

格式 (little-endian)：
  header: "SPD2" | date:int32(yyyymmdd) | nTiles:int32
  directory: nTiles x (key:int32, offset:int32, length:int32)   # offset 為檔案絕對位置
  tile blob (zlib deflate)，解壓後：
    nStrings:varint, 每個: len:varint + utf8
    nWays:varint, 每條:
      limit:u8 (0=無)  cls:u8  flags:u8 (bit0 橋 bit1 隧道 bit2 單行)
      name:varint  ref:varint   (字串索引，0=無；索引 i 對應字串表 i-1)
      nPts:varint
      第一點 lat,lon: zigzag varint (單位 1e-5 度)，之後為與前一點的差
瓦片：TILE=0.05 度，key = floor(lat/0.05)*100000 + floor(lon/0.05)
"""
import math, re, struct, sys, zlib, datetime
from collections import defaultdict
import osmium

TILE = 0.05
SCALE = 100000  # 1e-5 度
CLASSES = ["motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link",
           "secondary", "secondary_link", "tertiary", "tertiary_link",
           "unclassified", "residential", "living_street"]
CLS = {c: i for i, c in enumerate(CLASSES)}


def parse_maxspeed(s):
    if not s:
        return 0
    s = s.split(";")[0].strip()
    m = re.match(r"(\d+)\s*(mph)?", s)
    if not m:
        return 0
    v = int(m.group(1))
    if m.group(2):
        v = int(v * 1.609)
    return v if 5 <= v <= 150 else 0


def tile_key(lat, lon):
    return math.floor(lat / TILE) * 100000 + math.floor(lon / TILE)


def varint(n, out):
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return


def zigzag(n):
    return (n << 1) ^ (n >> 63)


def tiles_of(pts):
    """way 經過的所有瓦片（線段超過約 500 公尺時補點）。"""
    keys = set()
    prev = None
    for lat, lon in pts:
        if prev is not None:
            d = max(abs(lat - prev[0]), abs(lon - prev[1]))
            n = int(d / 0.005)
            for i in range(1, n):
                t = i / n
                keys.add(tile_key(prev[0] + (lat - prev[0]) * t, prev[1] + (lon - prev[1]) * t))
        keys.add(tile_key(lat, lon))
        prev = (lat, lon)
    return keys


class H(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.ways = []

    def way(self, w):
        hw = w.tags.get("highway")
        if hw not in CLS:
            return
        pts = []
        for n in w.nodes:
            if n.location.valid():
                pts.append((n.lat, n.lon))
        if len(pts) < 2:
            return
        flags = 0
        if w.tags.get("bridge") in ("yes", "viaduct"):
            flags |= 1
        if w.tags.get("tunnel") == "yes":
            flags |= 2
        if w.tags.get("oneway") == "yes":
            flags |= 4
        name = w.tags.get("name:zh") or w.tags.get("name") or ""
        self.ways.append((parse_maxspeed(w.tags.get("maxspeed")), CLS[hw], flags,
                          name, w.tags.get("ref", ""), pts))


def encode_tile(ways):
    strings, sidx = [], {}

    def sid(s):
        if not s:
            return 0
        if s not in sidx:
            strings.append(s)
            sidx[s] = len(strings)
        return sidx[s]

    body = bytearray()
    for limit, cls, flags, name, ref, pts in ways:
        body += bytes([limit, cls, flags])
        varint(sid(name), body)
        varint(sid(ref), body)
        varint(len(pts), body)
        plat = plon = 0
        for i, (lat, lon) in enumerate(pts):
            la, lo = round(lat * SCALE), round(lon * SCALE)
            varint(zigzag(la - plat), body)
            varint(zigzag(lo - plon), body)
            plat, plon = la, lo
    head = bytearray()
    varint(len(strings), head)
    for s in strings:
        b = s.encode("utf-8")
        varint(len(b), head)
        head += b
    varint(len(ways), head)
    return zlib.compress(bytes(head + body), 9)


def build(src, dst, date=None):
    h = H()
    h.apply_file(src, locations=True)
    tiles = defaultdict(list)
    for w in h.ways:
        for k in tiles_of(w[5]):
            tiles[k].append(w)
    keys = sorted(tiles)
    blobs = [encode_tile(tiles[k]) for k in keys]
    date = date or int(datetime.date.today().strftime("%Y%m%d"))
    pos = 12 + 12 * len(keys)
    out = bytearray(b"SPD2" + struct.pack("<ii", date, len(keys)))
    for k, b in zip(keys, blobs):
        out += struct.pack("<iii", k, pos, len(b))
        pos += len(b)
    for b in blobs:
        out += b
    open(dst, "wb").write(out)
    print(f"ways={len(h.ways)} tiles={len(keys)} bytes={len(out)}")


if __name__ == "__main__":
    build(sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else None)
