#!/usr/bin/env python3
"""Подписывает APK схемой v2 ключом, который лежит вне репозитория.

    tools/sign.py app-release-unsigned.apk gilavar.apk ключ.p12 файл_с_паролем
    tools/sign.py --new-key ключ.p12 файл_с_паролем

Подписывать все версии нужно одним ключом, иначе телефон не поставит новую поверх старой.
Схема: https://source.android.com/docs/security/features/apksigning/v2
"""
import hashlib, os, secrets, struct, sys
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as S
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from cryptography.hazmat.primitives.serialization import pkcs12

MAGIC = b'APK Sig Block 42'
V2, PADDING, RSA_PKCS1_SHA256 = 0x7109871a, 0x42726577, 0x0103
pre = lambda b: struct.pack('<I', len(b)) + b


def new_key(path, secret):
    import datetime as d
    if os.path.exists(path):
        sys.exit('ключ уже есть, второй не нужен')
    key = rsa.generate_private_key(65537, 3072)
    name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, 'Gilavar')])
    now = d.datetime(2027, 1, 1)
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key()).serial_number(x509.random_serial_number())
            .not_valid_before(now - d.timedelta(1)).not_valid_after(now + d.timedelta(365 * 40)).sign(key, hashes.SHA256()))
    password = secrets.token_urlsafe(24)
    for p, data in ((secret, password.encode()), (path, pkcs12.serialize_key_and_certificates(b'gilavar', key, cert, None, S.BestAvailableEncryption(password.encode())))):
        with open(os.open(p, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), 'wb') as f:
            f.write(data)
    print('ключ создан')


def sections(a):
    """Делит APK на содержимое, оглавление и конец; прежнюю подпись выбрасывает."""
    e = a.rfind(b'PK\x05\x06')
    while e >= 0 and e + 22 + struct.unpack_from('<H', a, e + 20)[0] != len(a):
        e = a.rfind(b'PK\x05\x06', 0, e)
    if e < 0:
        sys.exit('это не APK')
    size, start = struct.unpack_from('<II', a, e + 12)
    body = a[:start]
    if body[-16:] == MAGIC:
        body = body[:start - 8 - struct.unpack_from('<Q', body, start - 24)[0]]
    return body, a[start:start + size], a[e:]


def digest(parts):
    chunks = [p[i:i + (1 << 20)] for p in parts for i in range(0, len(p), 1 << 20)]
    top = b'\x5a' + struct.pack('<I', len(chunks)) + b''.join(hashlib.sha256(b'\xa5' + struct.pack('<I', len(c)) + c).digest() for c in chunks)
    return hashlib.sha256(top).digest()


def sign(source, target, store, secret):
    key, cert, _ = pkcs12.load_key_and_certificates(open(store, 'rb').read(), open(secret, 'rb').read().strip())
    body, directory, end = sections(open(source, 'rb').read())
    # в сверке смещение оглавления указывает на начало блока подписи
    end_seen = end[:16] + struct.pack('<I', len(body)) + end[20:]
    hashed = digest((body, directory, end_seen))
    signed = (pre(pre(struct.pack('<I', RSA_PKCS1_SHA256) + pre(hashed))) + pre(pre(cert.public_bytes(S.Encoding.DER))) + pre(b''))
    signature = key.sign(signed, padding.PKCS1v15(), hashes.SHA256())
    public = key.public_key().public_bytes(S.Encoding.DER, S.PublicFormat.SubjectPublicKeyInfo)
    signer = pre(signed) + pre(pre(struct.pack('<I', RSA_PKCS1_SHA256) + pre(signature))) + pre(public)
    pair = lambda i, v: struct.pack('<QI', len(v) + 4, i) + v
    pairs = pair(V2, pre(pre(signer)))
    # блок кратен 4096, чтобы оглавление начиналось с границы страницы
    gap = -(len(body) + 8 + len(pairs) + 12 + 24) % 4096
    pairs += pair(PADDING, b'\0' * gap)
    size = struct.pack('<Q', len(pairs) + 24)
    block = size + pairs + size + MAGIC
    with open(target, 'wb') as f:
        f.write(body + block + directory + end[:16] + struct.pack('<I', len(body) + len(block)) + end[20:])
    print(target, round(os.path.getsize(target) / 1e6, 1), 'МБ, отпечаток ключа', cert.fingerprint(hashes.SHA256()).hex()[:16])


if sys.argv[1] == '--new-key':
    new_key(*sys.argv[2:4])
else:
    sign(*sys.argv[1:5])
