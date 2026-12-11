"""Parse framework resources.arsc from android.jar: attribute formats, enum/flag values,
and public resource names -> ids. Output cached as JSON."""
import struct, zipfile, json, sys, os

def read_string_pool(buf, off):
    typ, hsz, size, count, scount, flags, sstart, stystart = struct.unpack_from('<HHIIIIII', buf, off)
    utf8 = bool(flags & 0x100)
    offs = struct.unpack_from('<%dI' % count, buf, off + hsz)
    base = off + sstart
    res = []
    for o in offs:
        p = base + o
        if utf8:
            n = buf[p]; p += 1
            if n & 0x80: p += 1
            n = buf[p]; p += 1
            if n & 0x80:
                n = ((n & 0x7f) << 8) | buf[p]; p += 1
            res.append(buf[p:p + n].decode('utf-8', 'replace'))
        else:
            n = struct.unpack_from('<H', buf, p)[0]; p += 2
            if n & 0x8000:
                n = ((n & 0x7fff) << 16) | struct.unpack_from('<H', buf, p)[0]; p += 2
            res.append(buf[p:p + 2 * n].decode('utf-16le', 'replace'))
    return res, size

def parse(buf):
    typ, hsz, size, pkgcount = struct.unpack_from('<HHII', buf, 0)
    off = hsz
    names = {}      # id -> "type/name"
    attrs = {}      # name -> {id, format, values{name:int}}
    raw_attr_maps = {}
    while off < len(buf):
        ctype, chsz, csize = struct.unpack_from('<HHI', buf, off)
        if ctype == 0x0001:
            pass
        elif ctype == 0x0200:
            pid = struct.unpack_from('<I', buf, off + 8)[0]
            typeStrOff, lastPublicType, keyStrOff = struct.unpack_from('<III', buf, off + 8 + 4 + 256)
            types, _ = read_string_pool(buf, off + typeStrOff)
            keys, _ = read_string_pool(buf, off + keyStrOff)
            p = off + chsz
            end = off + csize
            while p < end:
                t, th, ts = struct.unpack_from('<HHI', buf, p)
                if t == 0x0201:
                    tid, flags = buf[p + 8], buf[p + 9]
                    ecount, estart = struct.unpack_from('<II', buf, p + 12)
                    cfgsize = struct.unpack_from('<I', buf, p + 20)[0]
                    cfg = buf[p + 20:p + 20 + cfgsize]
                    is_default = all(b == 0 for b in cfg[4:])
                    tname = types[tid - 1]
                    if flags & 0x01:  # sparse
                        idx = []
                        for i in range(ecount):
                            ei, eo = struct.unpack_from('<HH', buf, p + th + 4 * i)
                            idx.append((ei, eo * 4))
                    else:
                        o = struct.unpack_from('<%dI' % ecount, buf, p + th)
                        idx = [(i, x) for i, x in enumerate(o) if x != 0xFFFFFFFF]
                    for ei, eo in idx:
                        ep = p + estart + eo
                        esz, eflags, key = struct.unpack_from('<HHI', buf, ep)
                        rid = (pid << 24) | (tid << 16) | ei
                        names[rid] = tname + '/' + keys[key]
                        if tname == 'attr' and is_default and (eflags & 1):
                            parent, cnt = struct.unpack_from('<II', buf, ep + 8)
                            mp = ep + esz
                            maps = []
                            for k in range(cnt):
                                nm, vs, r0, dt, data = struct.unpack_from('<IHBBI', buf, mp)
                                maps.append((nm, data))
                                mp += 12
                            raw_attr_maps[keys[key]] = (rid, maps)
                p += ts
        off += csize
    for an, (rid, maps) in raw_attr_maps.items():
        fmt = 0; vals = {}
        for nm, data in maps:
            if nm == 0x01000000:
                fmt = data
            elif (nm & 0xFFFF0000) == 0x01000000:
                pass
            else:
                n = names.get(nm, '')
                if '/' in n:
                    vals[n.split('/', 1)[1]] = data
        attrs[an] = {'id': rid, 'format': fmt, 'values': vals}
    byname = {v: k for k, v in names.items()}
    return attrs, byname

if __name__ == '__main__':
    jar = sys.argv[1]; out = sys.argv[2]
    with zipfile.ZipFile(jar) as z:
        buf = z.read('resources.arsc')
    attrs, byname = parse(buf)
    json.dump({'attrs': attrs, 'names': byname}, open(out, 'w'))
    print(len(attrs), 'attrs', len(byname), 'names')
    for a in ['orientation', 'layout_width', 'gravity', 'textStyle', 'colorPrimary', 'inputType', 'background']:
        print(a, attrs[a]['id'] and hex(attrs[a]['id']), hex(attrs[a]['format']), list(attrs[a]['values'].items())[:6])
