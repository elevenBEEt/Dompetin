"""Synthetic Indonesian bank / e-wallet e-receipts (screenshots), as OCR lines. All names and numbers are invented.

No public data set has these, so layouts are written from how such apps commonly lay out a receipt (title, big
amount, a label/value table with IDs). The split is by *layout*: a test layout is never seen in training or tuning.
Usage: python3 -I synth.py <out.tsv> [per_layout]
"""
import random, sys

OUT = sys.argv[1]
PER = int(sys.argv[2]) if len(sys.argv) > 2 else 150
rng = random.Random(20261221)

SHOPS = ['TOKO SERBA ADA', 'WARUNG BU SRI', 'KOPI NUSANTARA', 'MINIMARKET SEJAHTERA', 'APOTEK SEHAT SELALU',
         'BAKSO PAK KUMIS', 'ROTI ENAK BAKERY', 'SATE MADURA CAK DUL', 'LAUNDRY KILAT', 'BENGKEL JAYA MOTOR',
         'MIE AYAM BANGKA', 'KEDAI TEH MANIS', 'TOKO BUKU PELITA', 'PASAR SEGAR MART', 'NASI PADANG SEDERHANA',
         'BUDI SANTOSO', 'SITI RAHAYU', 'AGUS PRASETYO', 'DEWI LESTARI', 'RINA WULANDARI']
CITIES = ['JAKARTA SELATAN', 'JAKARTA UTARA', 'BANDUNG', 'SURABAYA', 'BEKASI', 'DEPOK', 'TANGERANG', 'BOGOR']
MON = ['Jan', 'Feb', 'Mar', 'Apr', 'Mei', 'Jun', 'Jul', 'Agu', 'Sep', 'Okt', 'Nov', 'Des']


def rupiah(n, style):
    s = '{:,}'.format(n).replace(',', '.')
    return {0: 'Rp ' + s, 1: 'Rp' + s, 2: 'IDR ' + s, 3: 'Rp ' + s + ',00', 4: '-Rp' + s, 5: 'Rp. ' + s}[style]


def digits(k):
    return ''.join(rng.choice('0123456789') for _ in range(k))


def alnum(k):
    return ''.join(rng.choice('ABCDEFGHJKLMNPQRSTUVWXYZ0123456789') for _ in range(k))


def amount():
    r = rng.random()
    if r < 0.35:
        n = rng.randint(1, 60) * 500
    elif r < 0.8:
        n = rng.randint(10, 400) * 1000
    else:
        n = rng.randint(400, 5000) * 1000 + rng.choice([0, 500])
    return max(n, 1000)


def when():
    y = rng.choice([2025, 2026])
    m = rng.randint(1, 12)
    d = rng.randint(1, 28)
    import datetime
    day = (datetime.date(y, m, d) - datetime.date(1970, 1, 1)).days
    hh, mm, ss = rng.randint(0, 23), rng.randint(0, 59), rng.randint(0, 59)
    f = rng.choice([
        '%02d/%02d/%d - %02d:%02d:%02d WIB' % (d, m, y, hh, mm, ss),
        '%d %s %d, %02d:%02d' % (d, MON[m - 1], y, hh, mm),
        '%02d %s %d %02d:%02d:%02d WIB' % (d, MON[m - 1], y, hh, mm, ss),
        '%02d-%02d-%d %02d:%02d' % (d, m, y, hh, mm),
        '%d %s %d' % (d, ['Januari', 'Februari', 'Maret', 'April', 'Mei', 'Juni', 'Juli', 'Agustus', 'September',
                          'Oktober', 'November', 'Desember'][m - 1], y),
    ])
    return day, f


class Page:
    """Lays out lines like a phone screenshot (1080 px wide)."""

    def __init__(self):
        self.y = rng.randint(120, 260)
        self.lines = []

    def text(self, t, size=34, x=60, center=False, gap=None):
        w = int(len(t) * size * 0.55)
        x = (1080 - w) // 2 if center else x
        self.lines.append([t, x, self.y, x + w, self.y + size])
        self.y += size + (gap if gap is not None else rng.randint(18, 40))

    def pair(self, label, value, size=32):
        """Label on the left, value right-aligned: ML Kit returns them as two lines."""
        wl = int(len(label) * size * 0.55)
        wv = int(len(value) * size * 0.55)
        jitter = rng.randint(-3, 3)
        self.lines.append([label, 60, self.y, 60 + wl, self.y + size])
        self.lines.append([value, 1020 - wv, self.y + jitter, 1020, self.y + size + jitter])
        self.y += size + rng.randint(26, 46)


def noisy(lines):
    """Light OCR noise: look-alike characters in a few lines; sometimes a line is split or two lines fused."""
    out = []
    swap = {'0': 'O', 'O': '0', '1': 'l', 'l': '1', '5': 'S', '8': 'B', 'B': '8', 'I': '1'}
    for t, l, tp, r, b in lines:
        if rng.random() < 0.04 and len(t) > 3:
            i = rng.randrange(len(t))
            if t[i] in swap:
                t = t[:i] + swap[t[i]] + t[i + 1:]
        out.append([t, l, tp, r, b])
    return out


def fuse_amount_and_date(page, amount_idx):
    """What the phone did on the user's BCA receipt: the big amount and the date under it came back as one line."""
    a, d = page.lines[amount_idx], page.lines[amount_idx + 1]
    page.lines[amount_idx] = [a[0] + ' ' + d[0], min(a[1], d[1]), a[2], max(a[3], d[3]), d[4]]
    del page.lines[amount_idx + 1]


# Each layout returns (page, total, day, shop). Distractor numbers are deliberate.
def bca_qris():
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS)
    p.text(rng.choice(['Pembayaran QRIS Berhasil', 'Transaksi Berhasil', 'PEMBAYARAN QRIS BERHASIL']), 40, center=True)
    ai = len(p.lines)
    p.text(rupiah(n, rng.choice([0, 1])), 72, center=True, gap=10)
    p.text(ds, 30, center=True)
    if rng.random() < 0.3:
        fuse_amount_and_date(p, ai)
    shop = (shop[:20] + ' ' + rng.choice(['', 'D', '7', 'CAB'])).strip()
    p.pair('Pembayaran ke', shop)
    p.pair('Pengakuisisi', rng.choice(['BCA', 'MANDIRI', 'BRI', 'BNI']))
    p.pair('Lokasi Merchant', rng.choice(CITIES))
    p.pair('Merchant PAN', '9360' + digits(12))
    p.pair('Terminal ID', alnum(8))
    p.pair('Dari', digits(10))
    p.pair('Customer PAN', '9360' + digits(12))
    p.pair('RRN', digits(12))
    p.pair('Ref', 'CARDLESS' + digits(14))
    return p, n, day, shop


def bca_transfer():
    p, n, (day, ds), who = Page(), amount(), when(), rng.choice(SHOPS[15:])
    p.text(rng.choice(['Transfer Berhasil', 'TRANSFER BERHASIL']), 42, center=True)
    p.text(rupiah(n, rng.choice([0, 1, 5])), 70, center=True)
    p.text(ds, 30, center=True)
    p.pair('Ke Rekening', digits(10))
    p.pair('Nama Penerima', who)
    p.pair('Bank', 'BCA')
    p.pair('Berita', rng.choice(['bayar kos', 'makan', '-', 'cicilan']))
    p.pair('Biaya', rupiah(0, 0))
    p.pair('No. Referensi', digits(16))
    return p, n, day, who


def gopay():
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS[:15])
    p.text(rng.choice(['Pembayaran berhasil', 'Kamu berhasil bayar']), 44)
    p.text(rupiah(n, rng.choice([1, 4])), 64)
    p.pair('Ke', shop.title())
    p.pair('Metode pembayaran', rng.choice(['GoPay Saldo', 'GoPay Coins + Saldo']))
    p.pair('Waktu', ds)
    p.pair('ID transaksi', alnum(20))
    if rng.random() < 0.5:
        p.pair('Hemat', rupiah(rng.randint(1, 5) * 1000, 1))
    return p, n, day, shop


def ovo():
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS[:15])
    p.text('Pembayaran Berhasil', 42, center=True)
    p.text(rupiah(n, 0), 66, center=True)
    p.text(ds, 28, center=True)
    p.pair('Merchant', shop)
    p.pair('Total Pembayaran', rupiah(n, 0))
    p.pair('Sumber Dana', rng.choice(['OVO Cash', 'OVO Points']))
    p.pair('OVO Points didapat', str(rng.randint(10, 500)))
    p.pair('No. Referensi', digits(12))
    return p, n, day, shop


def shopeepay():
    p, (day, ds), shop = Page(), when(), rng.choice(SHOPS[:15])
    sub = amount()
    disc = min(sub // 2, rng.choice([0, 0, 2000, 5000, 10000]))
    n = sub - disc
    p.text('Pembayaran Berhasil', 42, center=True)
    p.text(rupiah(n, 4), 64, center=True)
    p.pair('Penerima', shop)
    p.pair('Subtotal', rupiah(sub, 1))
    if disc:
        p.pair('Voucher Diskon', '-' + rupiah(disc, 1))
    p.pair('Total Pembayaran', rupiah(n, 1))
    p.pair('Metode', 'ShopeePay')
    p.pair('Waktu Transaksi', ds)
    p.pair('No. Transaksi', digits(18))
    return p, n, day, shop


def tokopedia():
    p, (day, ds) = Page(), when()
    shop = rng.choice(SHOPS[:15])
    items = [rng.randint(5, 200) * 1000 for _ in range(rng.randint(1, 3))]
    ship, fee = rng.choice([0, 9000, 12000, 18000]), rng.choice([1000, 2000, 3000])
    n = sum(items) + ship + fee
    p.text('INVOICE', 46)
    p.text('INV/%s/MPL/%s' % (digits(8), digits(10)), 28)
    p.pair('Penjual', shop)
    p.pair('Tanggal Pembelian', ds)
    for it in items:
        p.pair(rng.choice(['Kaos Polos', 'Casing HP', 'Kabel USB-C', 'Buku Tulis', 'Sepatu']) + ' x1', rupiah(it, 0))
    p.pair('Total Harga (%d Barang)' % len(items), rupiah(sum(items), 0))
    p.pair('Total Ongkos Kirim', rupiah(ship, 0))
    p.pair('Biaya Layanan', rupiah(fee, 0))
    p.pair('Total Belanja', rupiah(n, 0))
    p.pair('Metode Pembayaran', rng.choice(['BCA Virtual Account', 'GoPay', 'OVO']))
    return p, n, day, shop


def gojek():
    p, (day, ds) = Page(), when()
    fare = rng.randint(8, 80) * 1000
    disc = rng.choice([0, 0, 3000, 5000])
    n = max(fare - disc, 1000)
    p.text('Perjalanan selesai', 40)
    p.text(ds, 28)
    p.pair('Dari', 'Jl. Melati No. %d' % rng.randint(1, 200))
    p.pair('Ke', 'Jl. Kenanga No. %d' % rng.randint(1, 200))
    p.pair('Jarak', '%d,%d km' % (rng.randint(1, 30), rng.randint(0, 9)))
    p.pair('Biaya perjalanan', rupiah(fare, 1))
    if disc:
        p.pair('Diskon', '-' + rupiah(disc, 1))
    p.pair('Total dibayar', rupiah(n, 1))
    p.pair('Plat nomor', 'B %d %s' % (rng.randint(1000, 9999), alnum(3)))
    return p, n, day, 'Gojek'


def mandiri_qris():
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS[:15])
    p.text('Transaksi Berhasil!', 42, center=True)
    p.text(ds, 28, center=True)
    p.pair('Penerima', shop)
    p.pair('NMID', 'ID' + digits(13))
    p.pair('Nominal', rupiah(n, 0))
    p.pair('Biaya', rupiah(0, 0))
    p.pair('Total', rupiah(n, 0))
    p.pair('Sumber Dana', 'Tabungan ' + digits(4))
    p.pair('No. Referensi', digits(12))
    return p, n, day, shop


def mandiri_transfer():
    p, (day, ds), who = Page(), when(), rng.choice(SHOPS[15:])
    nom, fee = amount(), rng.choice([0, 2500, 6500])
    n = nom + fee
    p.text('Transfer Berhasil', 42)
    p.text(ds, 28)
    p.pair('Penerima', who)
    p.pair('Rekening Tujuan', digits(13))
    p.pair('Nominal Transfer', rupiah(nom, 3))
    p.pair('Biaya Admin', rupiah(fee, 3))
    p.pair('Total Transaksi', rupiah(n, 3))
    p.pair('Rekening Sumber', digits(13))
    p.pair('Nomor Referensi', digits(14))
    return p, n, day, who


def brimo():  # test-only layout
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS[:15])
    p.text('Pembayaran Berhasil', 42, center=True)
    p.text(ds, 28, center=True)
    ai = len(p.lines)
    p.text('Total', 30, center=True, gap=6)
    p.text(rupiah(n, 0), 64, center=True)
    p.pair('Nama Merchant', shop)
    p.pair('Lokasi', rng.choice(CITIES))
    p.pair('Nominal', rupiah(n, 0))
    p.pair('Biaya Admin', rupiah(0, 0))
    p.pair('Nomor Rekening', digits(4) + ' **** **** ' + digits(4))
    p.pair('No. Ref', digits(12))
    p.pair('Terminal ID', alnum(8))
    return p, n, day, shop


def dana():  # test-only layout
    p, n, (day, ds), shop = Page(), amount(), when(), rng.choice(SHOPS[:15])
    p.text('Transaksi Berhasil', 40)
    p.text(rupiah(n, 1), 60)
    p.text('Detail Transaksi', 34)
    p.pair('Bayar ke', shop)
    p.pair('Total Bayar', rupiah(n, 1))
    p.pair('Metode Pembayaran', 'Saldo DANA')
    p.pair('Tanggal', ds)
    p.pair('ID Transaksi', digits(20))
    p.pair('ID Merchant', digits(15))
    return p, n, day, shop


def grab():  # test-only layout
    p, (day, ds) = Page(), when()
    fare = rng.randint(10, 120) * 1000
    fee = rng.choice([2000, 3000, 4000])
    promo = rng.choice([0, 0, 5000, 10000])
    n = max(fare + fee - promo, 1000)
    p.text('Your ride receipt', 38)
    p.text(ds, 28)
    p.pair('Fare', rupiah(fare, 1))
    p.pair('Platform fee', rupiah(fee, 1))
    if promo:
        p.pair('Promo', '-' + rupiah(promo, 1))
    p.pair('Total', rupiah(n, 1))
    p.pair('Paid by', rng.choice(['OVO', 'Cash', 'Visa ****' + digits(4)]))
    p.pair('Booking ID', 'A-' + alnum(10))
    return p, n, day, 'Grab'


LAYOUTS = {
    'train': [bca_qris, bca_transfer, gopay, ovo, shopeepay, tokopedia, gojek],
    'dev': [mandiri_qris, mandiri_transfer],
    'test': [brimo, dana, grab],
}



def hard(lines):
    """The mistakes phone OCR really makes on such screenshots, all at once and often."""
    out = [list(l) for l in lines]
    is_price = lambda t: 'Rp' in t or 'IDR' in t
    # Two lines above each other come back as one ("Rp 6.900 21 Des 2026").
    for i in range(len(out) - 1):
        a, d = out[i], out[i + 1]
        centred = abs((a[1] + a[3]) - (d[1] + d[3])) < 60
        if is_price(a[0]) and centred and not is_price(d[0]) and rng.random() < 0.5:
            out[i] = [a[0] + ' ' + d[0], min(a[1], d[1]), a[2], max(a[3], d[3]), d[4]]
            del out[i + 1]
            break
    for l in out:
        if not is_price(l[0]):
            continue
        r = rng.random()
        if r < 0.2:
            l[0] = l[0].replace('Rp', rng.choice(['Rn', 'Ro', 'Ap', 'RP', 'Bp']), 1)
        elif r < 0.35 and '.' in l[0]:
            l[0] = l[0].replace('.', rng.choice(['. ', ', ', ' ']), 1)
        elif r < 0.45:
            at = [k for k, c in enumerate(l[0]) if c in '0158']
            if at:
                k = rng.choice(at)
                l[0] = l[0][:k] + {'0': 'O', '1': 'l', '5': 'S', '8': 'B'}[l[0][k]] + l[0][k + 1:]
        elif r < 0.55:
            l[0] = l[0].replace('Rp ', 'Rp').replace('Rp', '')
    if rng.random() < 0.3:
        k = rng.randrange(len(out))
        if not is_price(out[k][0]):
            del out[k]
    if rng.random() < 0.25:
        slope = rng.uniform(-0.03, 0.03)
        for l in out:
            dy = int((l[1] + l[3]) / 2 * slope)
            l[2] += dy
            l[4] += dy
    return out


with open(OUT, 'w') as out:
    for style in ('synth', 'hard'):
        for split, fns in LAYOUTS.items():
            for fn in fns:
                for i in range(PER):
                    page, total, day, shop = fn()
                    lines = noisy(page.lines) if style == 'synth' else hard(page.lines)
                    # Gojek / Grab receipts don't print a shop to find.
                    name = '-' if fn in (gojek, grab) else shop
                    out.write('### %s-%s-%04d\t%s\t%s-%s\t%d\t%d\t%s\n'
                              % (style, fn.__name__, i, split, style, fn.__name__, total, day, name))
                    for t, l, tp, r, b in lines:
                        out.write('%s\t%d\t%d\t%d\t%d\n' % (t, l, tp, r, b))
