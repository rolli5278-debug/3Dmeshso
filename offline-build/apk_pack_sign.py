#!/usr/bin/env python3
"""Package compiled resources + classes.dex + assets into an aligned APK, then sign it
with APK Signature Scheme v2 (RSA-2048 / SHA-256)."""
import os, sys, struct, zlib, hashlib, datetime, binascii
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa, padding

STORE_EXT = ('.png', '.jpg', '.jpeg', '.arsc', '.ogg', '.mp3', '.webp')


def build_zip(entries):
    """entries: list of (name, bytes). Stored entries aligned to 4 bytes."""
    out = bytearray()
    cd = bytearray()
    dostime, dosdate = 0, (2026 - 1980) << 9 | (12 << 5) | 10
    for name, data in entries:
        nb = name.encode('utf-8')
        crc = binascii.crc32(data) & 0xffffffff
        store = name.endswith(STORE_EXT) or name == 'resources.arsc'
        if store:
            method, comp = 0, data
        else:
            co = zlib.compressobj(9, zlib.DEFLATED, -15)
            comp = co.compress(data) + co.flush()
            method = 8
        off = len(out)
        extra = b''
        if store:
            dstart = off + 30 + len(nb)
            pad = (4 - dstart % 4) % 4
            extra = b'\x00' * pad
        out += struct.pack('<IHHHHHIIIHH', 0x04034b50, 20, 0x0800, method, dostime, dosdate, crc,
                           len(comp), len(data), len(nb), len(extra)) + nb + extra + comp
        cd += struct.pack('<IHHHHHHIIIHHHHHII', 0x02014b50, 20, 20, 0x0800, method, dostime, dosdate, crc,
                          len(comp), len(data), len(nb), 0, 0, 0, 0, 0, off) + nb
    cdoff = len(out)
    eocd = struct.pack('<IHHHHIIH', 0x06054b50, 0, 0, len(entries), len(entries), len(cd), cdoff, 0)
    return bytes(out), bytes(cd), eocd


def lp(b):
    return struct.pack('<I', len(b)) + b


def chunk_digest(sections):
    chunks = []
    for s in sections:
        for i in range(0, len(s), 1 << 20):
            c = s[i:i + (1 << 20)]
            chunks.append(hashlib.sha256(b'\xa5' + struct.pack('<I', len(c)) + c).digest())
    return hashlib.sha256(b'\x5a' + struct.pack('<I', len(chunks)) + b''.join(chunks)).digest()


def load_or_make_key(path):
    if os.path.exists(path + '.key'):
        key = serialization.load_pem_private_key(open(path + '.key', 'rb').read(), None)
        cert = x509.load_pem_x509_certificate(open(path + '.crt', 'rb').read())
        return key, cert
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, '3D Model Market'),
                      x509.NameAttribute(NameOID.ORGANIZATION_NAME, '3D Market Test'),
                      x509.NameAttribute(NameOID.COUNTRY_NAME, 'UZ')])
    now = datetime.datetime(2026, 1, 1)
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
            .serial_number(x509.random_serial_number()).not_valid_before(now)
            .not_valid_after(now + datetime.timedelta(days=365 * 30)).sign(key, hashes.SHA256()))
    open(path + '.key', 'wb').write(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                                                      serialization.NoEncryption()))
    open(path + '.crt', 'wb').write(cert.public_bytes(serialization.Encoding.PEM))
    return key, cert


def sign_v2(entries_blob, cd, eocd, key, cert):
    digest = chunk_digest([entries_blob, cd, eocd])  # eocd cd-offset == start of signing block
    ALG = 0x0103
    cert_der = cert.public_bytes(serialization.Encoding.DER)
    signed_data = lp(lp(struct.pack('<I', ALG) + lp(digest))) + lp(lp(cert_der)) + lp(b'')
    sig = key.sign(signed_data, padding.PKCS1v15(), hashes.SHA256())
    pub = key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    signer = lp(signed_data) + lp(lp(struct.pack('<I', ALG) + lp(sig))) + lp(pub)
    v2value = lp(lp(signer))
    pair = struct.pack('<Q', 4 + len(v2value)) + struct.pack('<I', 0x7109871a) + v2value
    size = len(pair) + 8 + 16
    block = struct.pack('<Q', size) + pair + struct.pack('<Q', size) + b'APK Sig Block 42'
    new_cdoff = len(entries_blob) + len(block)
    eocd2 = eocd[:16] + struct.pack('<I', new_cdoff) + eocd[20:]
    return entries_blob + block + cd + eocd2


def main():
    resdir, dex, assets, keybase, out = sys.argv[1:6]
    entries = []
    entries.append(('AndroidManifest.xml', open(os.path.join(resdir, 'AndroidManifest.xml'), 'rb').read()))
    entries.append(('classes.dex', open(dex, 'rb').read()))
    entries.append(('resources.arsc', open(os.path.join(resdir, 'resources.arsc'), 'rb').read()))
    for root, ds, fs in os.walk(os.path.join(resdir, 'res')):
        ds.sort()
        for f in sorted(fs):
            p = os.path.join(root, f)
            entries.append((os.path.relpath(p, resdir).replace(os.sep, '/'), open(p, 'rb').read()))
    if os.path.isdir(assets):
        for root, ds, fs in os.walk(assets):
            ds.sort()
            for f in sorted(fs):
                p = os.path.join(root, f)
                entries.append(('assets/' + os.path.relpath(p, assets).replace(os.sep, '/'), open(p, 'rb').read()))
    blob, cd, eocd = build_zip(entries)
    key, cert = load_or_make_key(keybase)
    apk = sign_v2(blob, cd, eocd, key, cert)
    open(out, 'wb').write(apk)
    print('APK written: %s (%d bytes, %d entries)' % (out, len(apk), len(entries)))
    print('cert SHA-256:', cert.fingerprint(hashes.SHA256()).hex())


if __name__ == '__main__':
    main()
