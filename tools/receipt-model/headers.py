"""Made-up Indonesian shop headers on top of real Indonesian receipts (CORD photos, whose own shop names were removed by
the publisher). Every name, address and number is invented.
    python3 -I headers.py <work>     reads receipts.tsv, writes headers.tsv
Kept apart, so a good score can't come from knowing the generator:
  train = train photos + random headers;  dev = dev photos + other names, other wording, other line orders;
  test  = test photos + EXAM, written by hand before anything was trained on this.
A name of "(none)" means the header is torn off or unreadable: then every sure answer is a wrong one.
"""
import collections, random, sys

W = sys.argv[1]
rng = random.Random(20261222)
pick, chance = rng.choice, lambda p: rng.random() < p
digits = lambda k: ''.join(rng.choice('0123456789') for _ in range(k))

V = {
    'train': dict(
        kind=['TOKO', 'WARUNG', 'KEDAI', 'KOPI', 'RM', 'APOTEK', 'BAKSO', 'SATE', 'MINIMARKET', 'BENGKEL', 'DEPOT', 'ES TEH', 'MIE AYAM', 'TOKO BANGUNAN', 'AYAM GEPREK', 'CAFE', 'SALON', 'SWALAYAN'],
        word=['MAJU', 'JAYA', 'BAROKAH', 'MAKMUR', 'SENTOSA', 'BERKAH', 'MULIA', 'ABADI', 'PELANGI', 'MELATI', 'BINTANG', 'SURYA', 'KENCANA', 'RAHAYU', 'BU TINI', 'PAK JOKO', 'MBAK YUL', 'CAK MAN', 'TIGA SAUDARA', 'BARU'],
        syl=['ra', 'no', 'ki', 'ta', 'lu', 'ma', 'so', 'be', 'di', 'van', 'mor', 'el'],
        tail=['', '', '', ' MART', ' BAKERY', ' COFFEE', ' STORE', ' KITCHEN', ' EXPRESS'],
        greet=['SELAMAT DATANG', 'Selamat Datang di', 'WELCOME', 'TERIMA KASIH'],
        tag=['Pusat Grosir & Eceran', 'Murah dan Lengkap', 'Fresh Every Day', 'Sejak 1987', 'Halal 100%'],
        street=['Kenanga', 'Mawar', 'Sudirman', 'Ahmad Yani', 'Diponegoro', 'Gajah Mada', 'Raya Bogor', 'Cendrawasih'],
        city=['Bandung', 'Jakarta Selatan', 'Surabaya', 'Bekasi', 'Semarang', 'Medan', 'Tangerang'],
        place=['Mall Taman Contoh Lt. 2', 'Plaza Contoh Unit 12', 'Ruko Contoh Blok A No. 5'],
        meta=['Kasir: Dewi', 'Kasir : 02/ANDI', 'No: 00%s', 'Meja: 5', 'Struk: %s', 'Shift 1', 'Dine In', 'Table 12', 'Order #%s', 'Opr: SITI', 'TAKE AWAY']),
    'dev': dict(
        kind=['TK', 'WARTEG', 'RUMAH MAKAN', 'PENYETAN', 'ANGKRINGAN', 'FARMA', 'TOKO BUKU', 'SOTO', 'GERAI', 'LAPAK', 'PECEL LELE', 'BUBUR AYAM', 'DAPUR', 'OPTIK', 'PETSHOP'],
        word=['LESTARI', 'CAHAYA', 'HARAPAN KITA', 'UTAMA', 'SUMBER REJEKI', 'MANDALA', 'BU ENDANG', 'MAS BRO', 'PUTRA DAERAH', 'KARTIKA', 'ANUGERAH', 'NIRWANA', 'GEMILANG', 'PAK DE'],
        syl=['zen', 'fu', 'ko', 'ri', 'san', 'te', 'ga', 'lo', 'pi', 'wen', 'ar', 'ju'],
        tail=['', '', '', ' HOUSE', ' PLACE', ' & CO', ' EATERY', ' CORNER', ' SUPERMARKET'],
        greet=['Halo, selamat berbelanja', 'STRUK PEMBELIAN', 'NOTA PENJUALAN', 'CUSTOMER COPY', 'SALES RECEIPT'],
        tag=['Rasa Bintang Lima', 'Belanja Hemat Setiap Hari', 'Good Food Good Mood', 'Est. 2015', 'Buka 24 Jam'],
        street=['Pahlawan', 'Merdeka', 'Veteran', 'Imam Bonjol', 'Kaliurang Km 5', 'Pemuda', 'Teuku Umar'],
        city=['Yogyakarta', 'Denpasar', 'Malang', 'Depok', 'Palembang', 'Makassar', 'Jakarta Barat'],
        place=['Grand Contoh City GF-08', 'Contoh Square LG 21', 'Pasar Contoh Los 14', 'Bandara Contoh Terminal 2'],
        meta=['Csr RINA', 'Cashier Budi S', 'Bill No %s', 'POS 03', 'Tbl 7 / Pax 2', 'Check No: %s', 'Server: Agus', 'Antrian %s', 'Pelanggan: Umum']),
}


def name(v):
    r = rng.random()
    if r < 0.45:
        n = pick(v['kind']) + ' ' + pick(v['word'])
    elif r < 0.55:
        n = pick(v['word']) + ' ' + pick(v['word'])
    else:
        n = ''.join(pick(v['syl']) for _ in range(rng.randint(2, 4))).upper() + pick(v['tail'])
    return n if chance(0.7) else n.title()


def header(split):
    """(text, size) lines and the shop's name."""
    v = V[split]
    case = str.upper if chance(0.5) else (lambda s: s)
    n = name(v)
    truth = n
    company = 'PT %s %s' % (n.upper().split()[-1] if chance(0.5) else pick(v['word']), pick(['INDONESIA', 'SEJAHTERA', 'PRATAMA', 'TBK', 'NUSANTARA']))
    company = [(case(company), 1.0)] if chance(0.3) else []
    line = n
    branch = []
    if chance(0.2):
        b = pick([pick(v['street']), pick(v['city'])]).upper()
        if chance(0.4):
            line = truth = n + pick([' - ', ' ']) + b
        else:
            branch = [(pick(['CABANG ', 'CAB. ', '', 'OUTLET ']) + b, 1.0)]
    big = [(line, pick([1.0, 1.0, 1.3, 1.6, 2.2]))]
    where = [(case(pick(v['place'])), 1.0)] if chance(0.3) else []
    if chance(0.8):
        where.append((case(pick(['Jl. ', 'JL ', 'Jln. ', 'Jalan ']) + pick(v['street']) + ' No. %d' % rng.randint(1, 250) + pick(['', ', ' + pick(v['city'])])), 1.0))
    if chance(0.6):
        where.append((case(pick(v['city'])) + pick(['', ' ' + digits(5)]), 1.0))
    if chance(0.6):
        where.append((pick(['Telp: 021-%s', 'Telp. 0%s', 'HP 08%s', 'WA: 08%s', '08%s']) % digits(8), 1.0))
    if chance(0.25):
        where.append(('NPWP: 0%s.%s' % (digits(1), digits(9)), 1.0))
    if chance(0.15):
        where.append((pick(['www.%s.co.id', 'IG: @%s']) % n.lower().replace(' ', '').replace('&', ''), 1.0))
    tag = [(pick(v['tag']), 1.0)] if chance(0.2) else []
    greet = [(pick(v['greet']), 1.0)] if chance(0.25) else []
    meta = [((m % digits(4)) if '%s' in m else m, 1.0) for m in rng.sample(v['meta'], rng.randint(0, 3))]
    if split == 'train':
        out = pick([greet + big + tag + branch + company + where, greet + big + company + branch + where + tag, greet + big + branch + tag + where,
                    company + big + branch + where, meta[:1] + greet + big + where + company]) + meta[1:]
    else:  # other orders: the company first, the address before the name, the till's lines on top
        out = pick([company + greet + big + where + branch + tag, greet + big + tag + where + company, meta[:1] + big + where, big + where + greet + branch]) + meta[1:]
    if chance(0.1):  # a logo read as rubbish
        out.insert(0, (pick(['oO', 'W~', 'aS)', 'CC0', 'Mee', 'Rl|I']), pick([1.5, 2.5])))
    if chance(0.12):  # card slips: the bank stands above the shop
        out.insert(0, (pick(['BCA', 'BANK MANDIRI', 'BRI', 'QRIS'] if split == 'train' else ['BNI', 'BANK BRI', 'CIMB NIAGA', 'BCA']), pick([1.0, 1.6])))
    if chance(0.07):  # the name is torn off or unreadable
        out = [l for l in out if l[0] != line and not l[0].startswith(('PT', 'IG', 'www'))]
        truth = '(none)'
    elif chance(0.05) and ' ' in line:  # a big name over two lines
        i = out.index(big[0])
        a, b = line.rsplit(' ', 1)
        out[i:i + 1] = [(a, big[0][1]), (b, big[0][1])]
    return out, truth


# Written by hand, in the ways such receipts look here. "=" marks the line with the name people use, "+" a tall line.
EXAM = '''=INDOTOKO|PT. INDOTOKO PRISMA TAMA|JL. ANGGREK 1 NO.9-10 JAKARTA UTARA|NPWP: 01.234.567.8-901.000|JL RAYA PASAR MINGGU 88|20.12.26-19:22/2.1.40/TEST-RINI/01
=ALFATOKO CIPUTAT RAYA|PT.SUMBER ALFA CONTOH,TBK|ALFA TOWER LT.12,TANGERANG|NPWP:01.336.238.9-054.000|Bon 1AB2CD34 Kasir : NURUL
+=SOLARITA|Cibubur Junction Lt.1|021-8775 0000|Meja 14  Tamu 3
=Kopi Kenangan Senja|Stasiun Contoh|Order ID 4471|Customer: Rizky
+=J.KOFFIE|DONUTS & COFFEE|Pondok Indah|PT JK Donat Indonesia
=HOKA HOKI BENTO|Margocity Lt. Ground|Depok|TAKE AWAY|Struk : 0231-1129
=Bakmi GG|Jl. Melawai IX No.2|Blok M Jakarta Selatan|Telp. 7250000
Selamat Datang|=RUMAH MAKAN PADANG SARI RATU|Jl. Fatmawati Raya 21|Telp 7690000|Kasir 1
=D'BESTO CHICKEN|Cab. Kalimulya|0812 9000 0000
=WR. TEGAL KHARISMA BAHARI|Jl Margonda|Buka 24 jam
=SUPERINDAH|Jl. Raya Bogor Km 29|PT LION SUPER INDAH|NPWP 01.234.567.8-092.000|Kasir: 1023 WATI
=HYPERTOKO|HYPERTOKO PEJATEN VILLAGE|Lantai LG|PT MATAHARI PUTRA CONTOH TBK
=APOTEK K-25|Jl. Kaliurang Km 6,2|Sleman Yogyakarta|0274 880000|SIA: 503/1234
=Guardina|Lippo Mall Contoh|PT Hero Contoh Tbk|TAX INVOICE
=CHATIME CONTOH|Aeon Mall BSD|Queue No. 87|Served by: Lala
PT. REKSO NASIONAL CONTOH|=McDonaldo's Kemang|Jl Kemang Raya 5|ORDER 77|TAX INVOICE
=KFD|KFD SALEMBA|PT FAST FOOD CONTOH TBK|Jl. Salemba Raya 71
+=ACE HARDWERE|LIVING WORLD ALAM SUTERA|PT ACE HARDWERE INDONESIA TBK
=MIE GACOANKU|Jl. Pajajaran 21 Bogor|Dine in|No. Meja 32|Nama: Tio
=SPBU 34-16712|JL. RAYA PARUNG|BOGOR|Shift : 2|No. Trans : 881234|Pulau/Pompa : 3
=Toko Bangunan Sinar Terang|Jual: Cat, Semen, Pipa, Besi|Jl. Raya Sawangan 17|Telp 021-7780000
NOTA|=TB. HARAPAN|Tuan/Toko: Pak Slamet|Depok
=es teler 78|Sejak 1982|Plaza Contoh Lt 3
=BREADLIFE|BREADTALKS|Artha Gading Mall
=ZARINA|Grand Indonesia|PT MITRA CONTOH PERKASA|Pramuniaga: 2231
=Laundry Bersih Wangi|Kiloan & Satuan|Jl. Kukusan Teknik No 9|WA 0857-0000-1111
=PASAR BUAH SEGAR|SEGAR ITU SEHAT|JL. KELAPA DUA|BEKASI
+=Janji Jiwo|Jilid 212|Jl. Tebet Raya
=ANEKA SARI RASA|OLEH-OLEH KHAS BANDUNG|Jl. Pasteur 33
=Klinik Gigi Senyum|drg. Contoh Ayu|Jl. Cinere Raya 4
=TRANSMART CONTOH|CILANDAK|Jl. TB Simatupang|Kasir : 0021
=Warunk Upnormala|Raden Saleh|Jakarta Pusat 10330|Waiter: Dimas
=BASO TAHU CUANKI SERAYU|JL SERAYU NO 2 BDG
=GRAMEDIO|MATRAMAN|JL. MATRAMAN RAYA 46|PT GRAMEDIO ASRI CONTOH
=PARKIR SEKURE|Gedung Contoh Office Park|B 1234 XYZ|Masuk 08:11
=Dapur Mama Lia|by order only|IG @dapurmamalia
=TOKO KUE HOLLANDIA|Kue Kering - Kue Basah|Jl. Wolter Monginsidi 27
Jl. Raya Contoh No 8|Telp 021 555 0000|Kasir : Rini
Selamat Berbelanja|Lantai 2|Jakarta Timur
TERIMA KASIH ATAS KUNJUNGAN ANDA|Kasir 04|Meja 2'''.split('\n')


def exam(i):
    out, truth = [], '(none)'
    for l in EXAM[i].split('|'):
        size = 2.0 if l.startswith('+') else 1.0
        l = l.lstrip('+')
        if l.startswith('='):
            l = truth = l[1:]
        out.append((l, size))
    return out, truth


LOOK = {'O': '0', '0': 'O', 'I': '1', '1': 'l', 'S': '5', 'B': '8', 'A': '4', 'E': 'F', 'e': 'c', 'n': 'r', 'm': 'n', 'i': 'l'}


def misread(t):
    out = []
    for c in t:
        r = rng.random()
        out.append(LOOK.get(c, c) if r < 0.03 else '' if r < 0.036 else c)
    t = ''.join(out)
    return t.replace(' ', '', 1) if chance(0.08) else t


def put(o, rid, split, src, lines, truth, ls):
    """Writes one receipt: the header above the photo's own lines."""
    h = sorted(b - t for _, _, t, _, b in ls)[len(ls) // 2]
    left, right, top = min(l[1] for l in ls), max(l[3] for l in ls), min(l[2] for l in ls)
    centred, gap = chance(0.8), rng.uniform(1.15, 1.7)
    y = top - rng.uniform(0.3, 2) * h - sum(s * h * gap for _, s in lines)
    made = []
    for t, s in lines:
        t = misread(t)
        w = len(t) * h * s * rng.uniform(0.45, 0.55)
        x = (left + right) / 2 - w / 2 + rng.uniform(-0.5, 0.5) * h if centred else left
        made.append((t, x, y, x + w, y + h * s * rng.uniform(0.85, 1.1)))
        y += s * h * gap
    down = max(0, -min(m[2] for m in made))  # keep everything on the page
    over = max(0, -min(m[1] for m in made))
    o.write('### %s\t%s\thead-%s\t-\t-\t%s\n' % (rid, split, src.split('-')[1], truth))
    for t, l, tp, r, b in made + ls:
        o.write('%s\t%d\t%d\t%d\t%d\n' % (t, l + over, tp + down, r + over, b + down))


def main():
    heads, body, cur = {}, collections.OrderedDict(), None
    for l in open(W + '/receipts.tsv'):
        if l.startswith('### '):
            p, cur = l[4:].rstrip('\n').split('\t'), None
            if p[2] in ('cord-rapid', 'cord-tess'):
                cur = p[0]
                heads[cur], body[cur] = p, []
        elif cur:
            p = l.rstrip('\n').split('\t')
            if len(p) == 5:
                body[cur].append((p[0], *map(int, p[1:])))
    count, seen = collections.Counter(), collections.Counter()
    with open(W + '/headers.tsv', 'w') as o:
        for rid, ls in body.items():
            if len(ls) < 4:
                continue
            _, split, src = heads[rid][:3]
            for v in range(1 if split == 'test' else 3):  # three shops per practice photo
                rng.seed('%s %d' % (rid, v))  # a receipt stays the same whatever else changes
                if split == 'test':
                    lines, truth = exam(seen[src] % len(EXAM))
                    seen[src] += 1
                else:
                    lines = []
                    while not lines:
                        lines, truth = header(split)
                put(o, '%s-head%d' % (rid, v), split, src, lines, truth, ls)
                count[split, truth == '(none)'] += 1
    print(dict(count))


main()
