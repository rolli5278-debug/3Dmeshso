#!/usr/bin/env python3
"""aapt-lite: a small Android resource compiler written for this project.
Compiles res/ (values, layout, drawable, color, menu, mipmap, xml) and AndroidManifest.xml
into binary XML + resources.arsc, and generates R.java.  Single default configuration only."""
import os, re, sys, json, struct
import xml.etree.ElementTree as ET

ANDROID_NS = 'http://schemas.android.com/apk/res/android'
TOOLS_NS = 'http://schemas.android.com/tools'
APP_NS = 'http://schemas.android.com/apk/res-auto'

# Res_value types
T_NULL, T_REF, T_ATTR, T_STRING, T_FLOAT, T_DIM, T_FRAC = 0, 1, 2, 3, 4, 5, 6
T_INT_DEC, T_INT_HEX, T_BOOL = 0x10, 0x11, 0x12
T_ARGB8, T_RGB8, T_ARGB4, T_RGB4 = 0x1c, 0x1d, 0x1e, 0x1f
# attr formats
F_REF, F_STR, F_INT, F_BOOL, F_COLOR, F_FLOAT, F_DIM, F_FRAC = 1, 2, 4, 8, 0x10, 0x20, 0x40, 0x80
F_ENUM, F_FLAGS = 0x10000, 0x20000

TYPE_ORDER = ['anim', 'animator', 'drawable', 'mipmap', 'layout', 'xml', 'raw', 'color',
              'dimen', 'string', 'style', 'id', 'menu', 'integer', 'bool', 'font']

UNITS = {'px': 0, 'dp': 1, 'dip': 1, 'sp': 2, 'pt': 3, 'in': 4, 'mm': 5}


class Err(Exception):
    pass


def complex_value(value, unit):
    neg = value < 0
    v = abs(value)
    bits = int(v * (1 << 23) + 0.5)
    if (bits & 0x7fffff) == 0:
        radix, shift = 0, 23
    elif (bits & ~0x7fffff) == 0:
        radix, shift = 3, 0
    elif (bits & ~0x7fffffff) == 0:
        radix, shift = 2, 8
    elif (bits & ~0x7fffffffff) == 0:
        radix, shift = 1, 16
    else:
        radix, shift = 0, 23
    mant = (bits >> shift) & 0xffffff
    if neg:
        mant = (-mant) & 0xffffff
    return ((mant << 8) | (radix << 4) | unit) & 0xffffffff


class StringPool:
    def __init__(self):
        self.strings = []
        self.index = {}

    def add(self, s):
        if s not in self.index:
            self.index[s] = len(self.strings)
            self.strings.append(s)
        return self.index[s]

    @staticmethod
    def _len8(n):
        return bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xff])

    def build(self):
        data = bytearray()
        offs = []
        for s in self.strings:
            offs.append(len(data))
            b = s.encode('utf-8')
            u16 = len(s.encode('utf-16le')) // 2
            data += self._len8(u16) + self._len8(len(b)) + b + b'\x00'
        while len(data) % 4:
            data += b'\x00'
        hsz = 28
        sstart = hsz + 4 * len(offs)
        size = sstart + len(data)
        out = struct.pack('<HHIIIIII', 0x0001, hsz, size, len(self.strings), 0, 0x100, sstart, 0)
        out += struct.pack('<%dI' % len(offs), *offs) + bytes(data)
        return out


class Compiler:
    def __init__(self, fw, package):
        self.fwattrs = fw['attrs']
        self.fwnames = fw['names']
        self.package = package
        self.res = {}          # type -> {name: entry}
        self.ids = {}          # (type,name) -> id (assigned later)
        self.files = {}        # out path -> bytes
        self.pending_xml = []  # (type, name, path, outpath)

    # ---------- collection ----------
    def declare(self, rtype, name, entry):
        self.res.setdefault(rtype, {})
        if name in self.res[rtype] and entry.get('kind') != 'id':
            if rtype == 'id':
                return
            raise Err('duplicate resource %s/%s' % (rtype, name))
        self.res[rtype].setdefault(name, entry)

    def scan(self, resdir):
        for d in sorted(os.listdir(resdir)):
            full = os.path.join(resdir, d)
            if not os.path.isdir(full):
                continue
            if '-' in d and d.split('-', 1)[0] != 'values':
                raise Err('qualifiers not supported: ' + d)
            base = d.split('-')[0]
            for f in sorted(os.listdir(full)):
                p = os.path.join(full, f)
                if base == 'values':
                    self.scan_values(p)
                    continue
                name, ext = os.path.splitext(f)
                if ext == '.xml':
                    out = 'res/%s/%s' % (base, f)
                    self.declare(base, name, {'kind': 'file', 'path': out})
                    self.pending_xml.append((base, name, p, out))
                    self.collect_ids(p)
                else:
                    if f.endswith('.9.png'):
                        raise Err('9-patch not supported')
                    out = 'res/%s/%s' % (base, f)
                    self.declare(base, name, {'kind': 'file', 'path': out})
                    self.files[out] = open(p, 'rb').read()

    def collect_ids(self, path):
        txt = open(path, encoding='utf-8').read()
        for m in re.finditer(r'"@\+id/([A-Za-z0-9_]+)"', txt):
            self.declare('id', m.group(1), {'kind': 'id'})

    def scan_values(self, path):
        root = ET.parse(path).getroot()
        for el in root:
            tag = el.tag
            name = el.get('name')
            if tag == 'string':
                self.declare('string', name, {'kind': 'string', 'value': self.text_of(el)})
            elif tag == 'color':
                self.declare('color', name, {'kind': 'value', 'value': el.text.strip(), 'fmt': F_COLOR | F_REF})
            elif tag == 'dimen':
                self.declare('dimen', name, {'kind': 'value', 'value': el.text.strip(), 'fmt': F_DIM | F_REF})
            elif tag == 'integer':
                self.declare('integer', name, {'kind': 'value', 'value': el.text.strip(), 'fmt': F_INT | F_REF})
            elif tag == 'bool':
                self.declare('bool', name, {'kind': 'value', 'value': el.text.strip(), 'fmt': F_BOOL | F_REF})
            elif tag == 'item' and el.get('type') == 'id':
                self.declare('id', name, {'kind': 'id'})
            elif tag == 'style':
                items = [(it.get('name'), (it.text or '').strip()) for it in el.findall('item')]
                self.declare('style', name, {'kind': 'style', 'parent': el.get('parent'), 'items': items})
            else:
                raise Err('unsupported values tag %s in %s' % (tag, path))

    @staticmethod
    def text_of(el):
        s = ''.join(el.itertext())
        s = s.strip()
        if len(s) >= 2 and s[0] == '"' and s[-1] == '"':
            s = s[1:-1]
        else:
            s = re.sub(r'\s+', ' ', s)
        out = []
        i = 0
        while i < len(s):
            c = s[i]
            if c == '\\' and i + 1 < len(s):
                n = s[i + 1]
                out.append({'n': '\n', 't': '\t', "'": "'", '"': '"', '\\': '\\', '@': '@', '?': '?'}.get(n, n))
                i += 2
                continue
            out.append(c)
            i += 1
        return ''.join(out)

    # ---------- id assignment ----------
    def assign_ids(self):
        self.types = [t for t in TYPE_ORDER if t in self.res]
        for t in self.res:
            if t not in TYPE_ORDER:
                raise Err('unknown type ' + t)
        for ti, t in enumerate(self.types):
            for ei, n in enumerate(sorted(self.res[t])):
                self.ids[(t, n)] = 0x7f000000 | ((ti + 1) << 16) | ei

    # ---------- value encoding ----------
    def resolve_ref(self, s):
        m = re.match(r'^@(\+)?(?:([A-Za-z0-9_.]+):)?([A-Za-z]+)/([A-Za-z0-9_.]+)$', s)
        if not m:
            raise Err('bad reference ' + s)
        plus, pkg, t, n = m.groups()
        if pkg == 'android':
            key = t + '/' + n
            if key not in self.fwnames:
                raise Err('unknown framework resource ' + s)
            return self.fwnames[key]
        if (t, n) not in self.ids:
            raise Err('unknown resource ' + s)
        return self.ids[(t, n)]

    def resolve_attr_ref(self, s):
        m = re.match(r'^\?(?:([A-Za-z0-9_.]+):)?(?:attr/)?([A-Za-z0-9_.]+)$', s)
        if not m:
            raise Err('bad attr ref ' + s)
        pkg, n = m.groups()
        if pkg != 'android':
            raise Err('only android attrs supported: ' + s)
        return self.fwattrs[n]['id']

    def encode(self, s, fmt, values=None, pool=None, ctx=''):
        """returns (type, data, rawstring_or_None)"""
        values = values or {}
        st = s.strip()
        if st == '@null':
            return T_REF, 0, None
        if st == '@empty':
            return T_NULL, 1, None
        if st.startswith('@') and not st.startswith('@@'):
            return T_REF, self.resolve_ref(st), None
        if st.startswith('?'):
            return T_ATTR, self.resolve_attr_ref(st), None
        if fmt & (F_ENUM | F_FLAGS) and values:
            parts = [p.strip() for p in st.split('|')]
            if all(p in values for p in parts):
                v = 0
                for p in parts:
                    v |= values[p]
                return (T_INT_HEX if fmt & F_FLAGS else T_INT_DEC), v & 0xffffffff, None
        if fmt & F_COLOR and st.startswith('#'):
            h = st[1:]
            if len(h) == 3:
                h = 'f' + h; typ = T_RGB4
            elif len(h) == 4:
                typ = T_ARGB4
            elif len(h) == 6:
                h = 'ff' + h; typ = T_RGB8
            elif len(h) == 8:
                typ = T_ARGB8
            else:
                raise Err('bad color ' + st)
            if len(h) == 4:
                h = ''.join(c * 2 for c in h)
            return typ, int(h, 16), None
        if fmt & F_DIM:
            m = re.match(r'^(-?[0-9]*\.?[0-9]+)(px|dp|dip|sp|pt|in|mm)$', st)
            if m:
                return T_DIM, complex_value(float(m.group(1)), UNITS[m.group(2)]), None
        if fmt & F_FRAC:
            m = re.match(r'^(-?[0-9]*\.?[0-9]+)(%p?)$', st)
            if m:
                return T_FRAC, complex_value(float(m.group(1)) / 100.0, 1 if m.group(2) == '%p' else 0), None
        if fmt & F_INT:
            if re.match(r'^-?[0-9]+$', st):
                return T_INT_DEC, int(st) & 0xffffffff, None
            if re.match(r'^0x[0-9a-fA-F]+$', st):
                return T_INT_HEX, int(st, 16) & 0xffffffff, None
        if fmt & F_BOOL and st in ('true', 'false'):
            return T_BOOL, 0xffffffff if st == 'true' else 0, None
        if fmt & F_FLOAT and re.match(r'^-?[0-9]*\.?[0-9]+([eE]-?[0-9]+)?$', st):
            return T_FLOAT, struct.unpack('<I', struct.pack('<f', float(st)))[0], None
        if fmt & F_STR or fmt == 0 or fmt == 0xffff:
            if st.startswith('@@') or st.startswith('\\@'):
                s = s.replace('\\@', '@', 1).replace('@@', '@', 1)
            return T_STRING, None, s
        raise Err('cannot encode %r (fmt=%x) %s' % (s, fmt, ctx))

    # ---------- binary XML ----------
    def compile_xml(self, path, is_manifest=False):
        tree = ET.parse(path)
        root = tree.getroot()
        # collect namespaces declared
        nsdecl = []
        for ev, data in ET.iterparse(path, events=['start-ns']):
            nsdecl.append(data)
        # attr names with ids first
        elements = list(root.iter())
        attr_infos = []  # per element list of (nsuri, name, rid, type, data, raw)
        attr_named = {}   # name -> rid for android attrs
        for el in elements:
            infos = []
            for k, v in el.attrib.items():
                if k.startswith('{'):
                    ns, n = k[1:].split('}')
                else:
                    ns, n = None, k
                if ns == TOOLS_NS:
                    continue
                if ns == ANDROID_NS:
                    if n not in self.fwattrs:
                        raise Err('unknown android attr %s in %s' % (n, path))
                    a = self.fwattrs[n]
                    fmt = a['format']
                    if fmt == 0:
                        fmt = 0xffff
                    t, d, raw = self.encode(v, fmt, a['values'], ctx='%s@%s' % (n, path))
                    infos.append((ns, n, a['id'], t, d, raw))
                    attr_named[n] = a['id']
                elif ns is None:
                    if n == 'style' or (v.startswith('@') and not is_manifest):
                        t, d, raw = self.encode(v, F_REF, ctx=path)
                    elif is_manifest and n in ('versionCode',):
                        t, d, raw = self.encode(v, F_INT)
                    else:
                        t, d, raw = T_STRING, None, v
                    infos.append((None, n, 0, t, d, raw))
                else:
                    raise Err('unsupported namespace %s in %s' % (ns, path))
            infos.sort(key=lambda x: (x[2] == 0, x[2], x[1]))
            attr_infos.append(infos)
        pool = StringPool()
        ordered = sorted(attr_named.items(), key=lambda kv: kv[1])
        resmap = []
        for n, rid in ordered:
            pool.add(n); resmap.append(rid)
        for pfx, uri in nsdecl:
            pool.add(pfx); pool.add(uri)
        for el, infos in zip(elements, attr_infos):
            pool.add(el.tag.split('}')[-1])
            for ns, n, rid, t, d, raw in infos:
                if ns: pool.add(ns)
                pool.add(n)
                if raw is not None:
                    pool.add(raw)
        body = bytearray()
        line = 1
        for pfx, uri in nsdecl:
            body += struct.pack('<HHIIIII', 0x0100, 16, 24, line, 0xffffffff, pool.index[pfx], pool.index[uri])

        def emit(el, idx_iter):
            nonlocal body
            infos = attr_infos[next(idx_iter)]
            tag = el.tag
            ns = 0xffffffff
            if tag.startswith('{'):
                nsu, tag = tag[1:].split('}')
                ns = pool.index[nsu]
            attrs = bytearray()
            id_i = cls_i = sty_i = 0
            for i, (ans, n, rid, t, d, raw) in enumerate(infos):
                if raw is not None:
                    rawi = pool.index[raw]
                    t, d = T_STRING, rawi
                else:
                    rawi = 0xffffffff
                attrs += struct.pack('<IIIHBBI', pool.index[ans] if ans else 0xffffffff, pool.index[n], rawi, 8, 0, t, d)
                if ans is None and n == 'id': id_i = i + 1
                if ans is None and n == 'class': cls_i = i + 1
                if ans is None and n == 'style': sty_i = i + 1
            size = 16 + 20 + len(attrs)
            body += struct.pack('<HHIII', 0x0102, 16, size, line, 0xffffffff)
            body += struct.pack('<IIHHHHHH', ns, pool.index[tag], 20, 20, len(infos), id_i, cls_i, sty_i)
            body += attrs
            for ch in el:
                emit(ch, idx_iter)
            body += struct.pack('<HHIIIII', 0x0103, 16, 24, line, 0xffffffff, ns, pool.index[tag])

        emit(root, iter(range(len(elements))))
        for pfx, uri in reversed(nsdecl):
            body += struct.pack('<HHIIIII', 0x0101, 16, 24, line, 0xffffffff, pool.index[pfx], pool.index[uri])
        sp = pool.build()
        rm = struct.pack('<HHI', 0x0180, 8, 8 + 4 * len(resmap)) + struct.pack('<%dI' % len(resmap), *resmap)
        total = 8 + len(sp) + len(rm) + len(body)
        return struct.pack('<HHI', 0x0003, 8, total) + sp + rm + bytes(body)

    # ---------- arsc ----------
    def build_arsc(self):
        gpool = StringPool()
        typepool = StringPool()
        keypool = StringPool()
        for t in self.types:
            typepool.add(t)
        type_chunks = bytearray()
        for ti, t in enumerate(self.types):
            tid = ti + 1
            names = sorted(self.res[t])
            spec = struct.pack('<HHIBBHI', 0x0202, 16, 16 + 4 * len(names), tid, 0, 0, len(names))
            spec += b'\x00' * (4 * len(names))
            entries = bytearray()
            offsets = []
            for n in names:
                e = self.res[t][n]
                k = keypool.add(n)
                offsets.append(len(entries))
                kind = e['kind']
                if kind == 'style':
                    parent = 0
                    p = e['parent']
                    if p:
                        if not p.startswith('@'):
                            p = ('@android:style/' + p[8:]) if p.startswith('android:') else '@style/' + p
                        parent = self.resolve_ref(p)
                    elif '.' in n and n.rsplit('.', 1)[0] in self.res.get('style', {}):
                        parent = self.ids[('style', n.rsplit('.', 1)[0])]
                    maps = []
                    for an, av in e['items']:
                        if not an.startswith('android:'):
                            raise Err('style item must be android attr: ' + an)
                        a = self.fwattrs[an[8:]]
                        fmt = a['format'] or 0xffff
                        ty, d, raw = self.encode(av, fmt, a['values'], ctx='style %s' % n)
                        if raw is not None:
                            d = gpool.add(raw)
                        maps.append((a['id'], ty, d))
                    maps.sort()
                    entries += struct.pack('<HHIII', 16, 1, k, parent, len(maps))
                    for rid, ty, d in maps:
                        entries += struct.pack('<IHBBI', rid, 8, 0, ty, d)
                else:
                    if kind == 'file':
                        ty, d = T_STRING, gpool.add(e['path'])
                    elif kind == 'string':
                        ty, d = T_STRING, gpool.add(e['value'])
                    elif kind == 'id':
                        ty, d = T_BOOL, 0
                    else:
                        ty, d, raw = self.encode(e['value'], e['fmt'], ctx='%s/%s' % (t, n))
                        if raw is not None:
                            d = gpool.add(raw)
                    entries += struct.pack('<HHI', 8, 0, k) + struct.pack('<HBBI', 8, 0, ty, d)
            config = struct.pack('<I', 64) + b'\x00' * 60
            hsz = 20 + len(config)
            estart = hsz + 4 * len(names)
            tchunk = struct.pack('<HHIBBHII', 0x0201, hsz, estart + len(entries), tid, 0, 0, len(names), estart)
            tchunk += config + struct.pack('<%dI' % len(offsets), *offsets) + bytes(entries)
            type_chunks += spec + tchunk
        tp = typepool.build()
        kp = keypool.build()
        name16 = self.package.encode('utf-16le')[:254]
        name16 += b'\x00' * (256 - len(name16))
        phsz = 288
        pkg = struct.pack('<HHII', 0x0200, phsz, phsz + len(tp) + len(kp) + len(type_chunks), 0x7f)
        pkg += name16 + struct.pack('<IIIII', phsz, len(self.types), phsz + len(tp), 0, 0)
        pkg += tp + kp + bytes(type_chunks)
        gp = gpool.build()
        return struct.pack('<HHII', 0x0002, 12, 12 + len(gp) + len(pkg), 1) + gp + pkg

    def r_java(self):
        out = ['/* AUTO-GENERATED by aapt-lite. Do not modify. */', 'package %s;' % self.package, '',
               'public final class R {']
        for t in self.types:
            out.append('    public static final class %s {' % t)
            for n in sorted(self.res[t]):
                out.append('        public static final int %s = 0x%08x;' % (n.replace('.', '_'), self.ids[(t, n)]))
            out.append('    }')
        out.append('}')
        return '\n'.join(out) + '\n'


def main():
    import argparse
    ap = argparse.ArgumentParser()
    ap.add_argument('--fw', required=True)
    ap.add_argument('--res', required=True)
    ap.add_argument('--manifest', required=True)
    ap.add_argument('--package', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--rjava', required=True)
    a = ap.parse_args()
    fw = json.load(open(a.fw))
    c = Compiler(fw, a.package)
    c.scan(a.res)
    c.assign_ids()
    for t, n, p, outp in c.pending_xml:
        c.files[outp] = c.compile_xml(p)
    c.files['AndroidManifest.xml'] = c.compile_xml(a.manifest, is_manifest=True)
    c.files['resources.arsc'] = c.build_arsc()
    for k, v in c.files.items():
        dst = os.path.join(a.out, k)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        open(dst, 'wb').write(v)
    rdir = os.path.join(a.rjava, *a.package.split('.'))
    os.makedirs(rdir, exist_ok=True)
    open(os.path.join(rdir, 'R.java'), 'w').write(c.r_java())
    print('aapt-lite: %d resources, %d files' % (len(c.ids), len(c.files)))


if __name__ == '__main__':
    try:
        main()
    except Err as e:
        print('aapt-lite error:', e)
        sys.exit(1)
