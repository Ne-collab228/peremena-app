package com.schedulewidget;

/**
 * Минимальный генератор QR-кода: byte mode, уровень коррекции M, версии 1..10, маска по штрафам.
 * encode() возвращает матрицу size×size (true = тёмный модуль) без тихой зоны.
 */
final class Qr {
    private Qr() {}

    // коррекция M: байт коррекции на блок и число блоков для версий 1..10
    private static final int[] ECC_PER_BLOCK = {10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] NUM_BLOCKS = {1, 1, 1, 2, 2, 4, 4, 4, 5, 5};

    /** @throws IllegalArgumentException если данные не влезают в версию 10 (213 байт). */
    static boolean[][] encode(byte[] data) {
        int ver = 0;
        for (int v = 1; v <= 10; v++) {
            int cap = rawCodewords(v) - ECC_PER_BLOCK[v - 1] * NUM_BLOCKS[v - 1];
            int lenBits = v < 10 ? 8 : 16;
            if (4 + lenBits + 8 * data.length <= cap * 8) { ver = v; break; }
        }
        if (ver == 0) throw new IllegalArgumentException("too long");
        int dataCw = rawCodewords(ver) - ECC_PER_BLOCK[ver - 1] * NUM_BLOCKS[ver - 1];

        // --- битовый поток ---
        int[] bits = new int[dataCw * 8 + 64];
        int n = 0;
        n = put(bits, n, 4, 4);                       // режим byte = 0100
        n = put(bits, n, data.length, ver < 10 ? 8 : 16);
        for (byte b : data) n = put(bits, n, b & 0xFF, 8);
        n += Math.min(4, dataCw * 8 - n);             // терминатор (нули)
        n = (n + 7) / 8 * 8;
        for (int pad = 0xEC; n < dataCw * 8; pad ^= 0xEC ^ 0x11) n = put(bits, n, pad, 8);
        byte[] cw = new byte[dataCw];
        for (int i = 0; i < dataCw * 8; i++) cw[i >> 3] |= bits[i] << (7 - (i & 7));

        byte[] all = addEccAndInterleave(cw, ver);

        // --- матрица ---
        int size = ver * 4 + 17;
        boolean[][] m = new boolean[size][size];
        boolean[][] fn = new boolean[size][size];
        drawFunction(m, fn, ver, size);
        drawCodewords(m, fn, all, size);

        int best = 0;
        long bestPen = Long.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            applyMask(m, fn, mask, size);
            drawFormat(m, fn, mask, size);
            long p = penalty(m, size);
            if (p < bestPen) { bestPen = p; best = mask; }
            applyMask(m, fn, mask, size);             // снять маску
        }
        applyMask(m, fn, best, size);
        drawFormat(m, fn, best, size);
        return m;
    }

    private static int put(int[] bits, int pos, int val, int len) {
        for (int i = len - 1; i >= 0; i--) bits[pos++] = (val >>> i) & 1;
        return pos;
    }

    private static int rawCodewords(int v) {
        int r = (16 * v + 128) * v + 64;
        if (v >= 2) {
            int a = v / 7 + 2;
            r -= (25 * a - 10) * a - 55;
            if (v >= 7) r -= 36;
        }
        return r / 8;
    }

    // ---------- Рид-Соломон ----------
    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private static int[] divisor(int deg) {
        int[] r = new int[deg];
        r[deg - 1] = 1;
        int root = 1;
        for (int i = 0; i < deg; i++) {
            for (int j = 0; j < deg; j++) {
                r[j] = mul(r[j], root);
                if (j + 1 < deg) r[j] ^= r[j + 1];
            }
            root = mul(root, 2);
        }
        return r;
    }

    private static int[] remainder(byte[] d, int off, int len, int[] div) {
        int[] rem = new int[div.length];
        for (int k = 0; k < len; k++) {
            int f = (d[off + k] & 0xFF) ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, rem.length - 1);
            rem[rem.length - 1] = 0;
            for (int i = 0; i < rem.length; i++) rem[i] ^= mul(div[i], f);
        }
        return rem;
    }

    private static byte[] addEccAndInterleave(byte[] data, int ver) {
        int blocks = NUM_BLOCKS[ver - 1], ecc = ECC_PER_BLOCK[ver - 1];
        int raw = rawCodewords(ver);
        int numShort = blocks - raw % blocks;
        int shortLen = raw / blocks;
        int[] div = divisor(ecc);
        int[][] blk = new int[blocks][];
        int k = 0;
        for (int i = 0; i < blocks; i++) {
            int dl = shortLen - ecc + (i < numShort ? 0 : 1);
            int[] rem = remainder(data, k, dl, div);
            int[] b = new int[shortLen + 1];
            for (int j = 0; j < dl; j++) b[j] = data[k + j] & 0xFF;
            // для короткого блока позиция dl остаётся «дыркой» (пропускается при склейке)
            for (int j = 0; j < ecc; j++) b[shortLen - ecc + 1 + j] = rem[j];
            blk[i] = b;
            k += dl;
        }
        byte[] out = new byte[raw];
        int o = 0;
        for (int i = 0; i <= shortLen; i++)
            for (int j = 0; j < blocks; j++)
                if (i != shortLen - ecc || j >= numShort) out[o++] = (byte) blk[j][i];
        if (o != raw) throw new IllegalStateException("interleave");
        return out;
    }

    // ---------- служебные узоры ----------
    private static void set(boolean[][] m, boolean[][] fn, int x, int y, boolean v) {
        m[y][x] = v;
        fn[y][x] = true;
    }

    private static int[] alignPos(int ver, int size) {
        if (ver == 1) return new int[0];
        int a = ver / 7 + 2;
        int step = (ver * 8 + a * 3 + 5) / (a * 4 - 4) * 2;
        int[] r = new int[a];
        r[0] = 6;
        for (int i = a - 1, pos = size - 7; i >= 1; i--, pos -= step) r[i] = pos;
        return r;
    }

    private static void drawFunction(boolean[][] m, boolean[][] fn, int ver, int size) {
        for (int i = 0; i < size; i++) {
            set(m, fn, 6, i, i % 2 == 0);
            set(m, fn, i, 6, i % 2 == 0);
        }
        finder(m, fn, 3, 3, size);
        finder(m, fn, size - 4, 3, size);
        finder(m, fn, 3, size - 4, size);
        int[] ap = alignPos(ver, size);
        for (int i = 0; i < ap.length; i++)
            for (int j = 0; j < ap.length; j++) {
                if ((i == 0 && j == 0) || (i == 0 && j == ap.length - 1) || (i == ap.length - 1 && j == 0)) continue;
                for (int dy = -2; dy <= 2; dy++)
                    for (int dx = -2; dx <= 2; dx++)
                        set(m, fn, ap[i] + dx, ap[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        drawFormat(m, fn, 0, size);                   // резерв места под формат
        if (ver >= 7) {
            int rem = ver;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = ver << 12 | rem;
            for (int i = 0; i < 18; i++) {
                boolean b = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, c = i / 3;
                set(m, fn, a, c, b);
                set(m, fn, c, a, b);
            }
        }
    }

    private static void finder(boolean[][] m, boolean[][] fn, int cx, int cy, int size) {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++) {
                int d = Math.max(Math.abs(dx), Math.abs(dy));
                int x = cx + dx, y = cy + dy;
                if (x >= 0 && x < size && y >= 0 && y < size) set(m, fn, x, y, d != 2 && d != 4);
            }
    }

    private static void drawFormat(boolean[][] m, boolean[][] fn, int mask, int size) {
        int data = 0 << 3 | mask;                     // уровень M = 00
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, fn, 8, i, bit(bits, i));
        set(m, fn, 8, 7, bit(bits, 6));
        set(m, fn, 8, 8, bit(bits, 7));
        set(m, fn, 7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(m, fn, 14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(m, fn, size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(m, fn, 8, size - 15 + i, bit(bits, i));
        set(m, fn, 8, size - 8, true);
    }

    private static boolean bit(int x, int i) { return ((x >>> i) & 1) != 0; }

    private static void drawCodewords(boolean[][] m, boolean[][] fn, byte[] data, int size) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++)
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean up = ((right + 1) & 2) == 0;
                    int y = up ? size - 1 - vert : vert;
                    if (!fn[y][x] && i < data.length * 8) {
                        m[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
        }
    }

    private static void applyMask(boolean[][] m, boolean[][] fn, int mask, int size) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                boolean inv;
                switch (mask) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (!fn[y][x] && inv) m[y][x] = !m[y][x];
            }
    }

    // ---------- штрафы по спецификации ----------
    private static long penalty(boolean[][] m, int size) {
        long p = 0;
        int dark = 0;
        for (int t = 0; t < 2; t++) {                 // t=0 строки, t=1 столбцы
            for (int a = 0; a < size; a++) {
                int run = 1;
                int hist = 0;                         // последние 11 модулей
                for (int b = 0; b < size; b++) {
                    boolean c = t == 0 ? m[a][b] : m[b][a];
                    if (t == 0 && c) dark++;
                    if (b > 0) {
                        boolean pv = t == 0 ? m[a][b - 1] : m[b - 1][a];
                        if (pv == c) { run++; if (run == 5) p += 3; else if (run > 5) p += 1; }
                        else run = 1;
                    }
                    hist = ((hist << 1) | (c ? 1 : 0)) & 0x7FF;
                    if (b >= 10 && (hist == 0x5D0 || hist == 0x05D)) p += 40;   // 10111010000 / 00001011101
                }
            }
        }
        for (int y = 0; y + 1 < size; y++)
            for (int x = 0; x + 1 < size; x++) {
                boolean c = m[y][x];
                if (c == m[y][x + 1] && c == m[y + 1][x] && c == m[y + 1][x + 1]) p += 3;
            }
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        p += Math.max(0, k) * 10;
        return p;
    }
}
