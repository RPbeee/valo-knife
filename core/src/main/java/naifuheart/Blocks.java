package naifuheart;

import java.nio.ByteBuffer;

/** Unpacks BC1, BC5 and BC7 for graphics APIs that do not take them. */
final class Blocks {
    // Which part of a BC7 block each pixel belongs to: one bit, or two for blocks of three parts.
    private static final int[] TWO = {
        0xcccc, 0x8888, 0xeeee, 0xecc8, 0xc880, 0xfeec, 0xfec8, 0xec80, 0xc800, 0xffec, 0xfe80, 0xe800, 0xffe8, 0xff00, 0xfff0, 0xf000,
        0xf710, 0x008e, 0x7100, 0x08ce, 0x008c, 0x7310, 0x3100, 0x8cce, 0x088c, 0x3110, 0x6666, 0x366c, 0x17e8, 0x0ff0, 0x718e, 0x399c,
        0xaaaa, 0xf0f0, 0x5a5a, 0x33cc, 0x3c3c, 0x55aa, 0x9696, 0xa55a, 0x73ce, 0x13c8, 0x324c, 0x3bdc, 0x6996, 0xc33c, 0x9966, 0x0660,
        0x0272, 0x04e4, 0x4e40, 0x2720, 0xc936, 0x936c, 0x39c6, 0x639c, 0x9336, 0x9cc6, 0x817e, 0xe718, 0xccf0, 0x0fcc, 0x7744, 0xee22};
    private static final int[] THREE = {
        0xaa685050, 0x6a5a5040, 0x5a5a4200, 0x5450a0a8, 0xa5a50000, 0xa0a05050, 0x5555a0a0, 0x5a5a5050, 0xaa550000, 0xaa555500, 0xaaaa5500,
        0x90909090, 0x94949494, 0xa4a4a4a4, 0xa9a59450, 0x2a0a4250, 0xa5945040, 0x0a425054, 0xa5a5a500, 0x55a0a0a0, 0xa8a85454, 0x6a6a4040,
        0xa4a45000, 0x1a1a0500, 0x0050a4a4, 0xaaa59090, 0x14696914, 0x69691400, 0xa08585a0, 0xaa821414, 0x50a4a450, 0x6a5a0200, 0xa9a58000,
        0x5090a0a8, 0xa8a09050, 0x24242424, 0x00aa5500, 0x24924924, 0x24499224, 0x50a50a50, 0x500aa550, 0xaaaa4444, 0x66660000, 0xa5a0a5a0,
        0x50a050a0, 0x69286928, 0x44aaaa44, 0x66666600, 0xaa444444, 0x54a854a8, 0x95809580, 0x96969600, 0xa85454a8, 0x80959580, 0xaa141414,
        0x96960000, 0xaaaa1414, 0xa05050a0, 0xa0a5a5a0, 0x96000000, 0x40804080, 0xa9a8a9a8, 0xaaaaaa44, 0x2a4a5254};
    // The pixels after the first whose index lacks its highest bit, as hex digits: of two parts, then both of three.
    private static final String ANCHOR = "fffffffffffffffff282288f28228822ff6828ff28222ff66268ff22fffff22f";
    private static final String ANCHOR_2 = "33ff83ff88666533338f336a588685ff8f356a8ff3f5ffff3f55585a5a8dfc33";
    private static final String ANCHOR_3 = "f883ff38fffffff8f8f3f8f83f6affa8f3faa89a6f8f3668f3ffffffffff3ff8";
    private static final int[][] WEIGHTS = {
        null, null, {0, 21, 43, 64}, {0, 9, 18, 27, 37, 46, 55, 64}, {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64}};
    /** Per mode: parts, partition bits, rotation bits, index choice, colour, alpha, own and shared low bits, index bits of both sets. */
    private static final int[][] MODES = {
        {3, 4, 0, 0, 4, 0, 1, 0, 3, 0}, {2, 6, 0, 0, 6, 0, 0, 1, 3, 0}, {3, 6, 0, 0, 5, 0, 0, 0, 2, 0}, {2, 6, 0, 0, 7, 0, 1, 0, 2, 0},
        {1, 0, 2, 1, 5, 6, 0, 0, 2, 3}, {1, 0, 2, 0, 7, 8, 0, 0, 2, 2}, {1, 0, 0, 0, 7, 7, 1, 0, 4, 0}, {2, 6, 0, 0, 5, 5, 1, 0, 2, 0}};

    private final int[] pixels = new int[16];       // red in the lowest byte
    private final int[][] ends = new int[6][4];
    private final int[] first = new int[16], second = new int[16];
    private long low, high;
    private int at;

    /** Writes red and green or all four channels, depending on {@code to}. */
    static void unpack(Format from, int width, int height, ByteBuffer in, Format to, ByteBuffer out) {
        Blocks blocks = new Blocks();
        int position = 0;
        for (int y = 0; y < height; y += 4) for (int x = 0; x < width; x += 4, position += from.size) {
            switch (from) {
                case BC1 -> blocks.bc1(in.getLong(position));
                case BC5 -> blocks.bc5(in.getLong(position), in.getLong(position + 8));
                case BC7 -> blocks.bc7(in.getLong(position), in.getLong(position + 8));
                default -> throw new IllegalArgumentException(from.name());
            }
            for (int i = 0; i < 16; ++i) {
                int target = ((y + i / 4) * width + x + i % 4) * to.size, pixel = blocks.pixels[i];
                for (int c = 0; c < to.size; ++c) out.put(target + c, (byte) (pixel >> 8 * c));
            }
        }
    }

    private void bc1(long block) {
        int a = (int) block & 0xffff, b = (int) (block >> 16) & 0xffff;
        for (int i = 0; i < 16; ++i) {
            int index = (int) (block >>> 32 + 2 * i) & 3, pixel = 0;
            if (a <= b && index == 3) {
                pixels[i] = 0;
                continue;
            }
            for (int c = 0; c < 3; ++c) {
                int p = channel(a, c), q = channel(b, c);
                pixel |= (index == 0 ? p : index == 1 ? q : a <= b ? (p + q) / 2 : index == 2 ? (2 * p + q) / 3 : (p + 2 * q) / 3) << 8 * c;
            }
            pixels[i] = pixel | 0xff000000;
        }
    }

    private static int channel(int color, int c) {
        int v = c == 0 ? color >> 11 : c == 1 ? color >> 5 & 63 : color & 31;
        return c == 1 ? v << 2 | v >> 4 : v << 3 | v >> 2;
    }

    private void bc5(long red, long green) {
        for (int i = 0; i < 16; ++i) pixels[i] = bc4(red, i) | bc4(green, i) << 8 | 0xff000000;
    }

    private static int bc4(long block, int i) {
        int a = (int) block & 255, b = (int) (block >> 8) & 255, index = (int) (block >>> 16 + 3 * i) & 7;
        if (index < 2) return index == 0 ? a : b;
        if (a > b) return ((8 - index) * a + (index - 1) * b + 3) / 7;
        return index == 6 ? 0 : index == 7 ? 255 : ((6 - index) * a + (index - 1) * b + 2) / 5;
    }

    private int bits(int count) {
        long value = at >= 64 ? high >>> at - 64 : at == 0 ? low : low >>> at | high << 64 - at;
        at += count;
        return (int) value & (1 << count) - 1;
    }

    private void bc7(long low, long high) {
        this.low = low;
        this.high = high;
        int number = Long.numberOfTrailingZeros(low);
        if (number > 7) {
            java.util.Arrays.fill(pixels, 0);
            return;
        }
        int[] mode = MODES[number];
        at = number + 1;
        int parts = mode[0], partition = bits(mode[1]), rotation = bits(mode[2]);
        boolean swap = bits(mode[3]) != 0;
        for (int c = 0; c < 4; ++c)
            for (int e = 0; e < parts * 2; ++e) ends[e][c] = bits(mode[c < 3 ? 4 : 5]);
        int shared = 0;
        for (int e = 0; e < parts * 2; ++e) {
            int extra = mode[6] + mode[7];
            if (mode[6] != 0 || mode[7] != 0 && e % 2 == 0) shared = bits(1);
            for (int c = 0; c < 4; ++c) {
                int size = mode[c < 3 ? 4 : 5];
                if (size == 0) {
                    ends[e][c] = 255;
                    continue;
                }
                int v = extra != 0 ? ends[e][c] << 1 | shared : ends[e][c];
                size += extra;
                ends[e][c] = v << 8 - size | v >> 2 * size - 8;
            }
        }
        int anchor = parts == 1 ? 0 : digit(parts == 2 ? ANCHOR : ANCHOR_2, partition), other = parts == 3 ? digit(ANCHOR_3, partition) : 0;
        for (int i = 0; i < 16; ++i) first[i] = bits(i == 0 || i == anchor || i == other ? mode[8] - 1 : mode[8]);
        if (mode[9] != 0) for (int i = 0; i < 16; ++i) second[i] = bits(i == 0 ? mode[9] - 1 : mode[9]);
        for (int i = 0; i < 16; ++i) {
            int part = parts == 1 ? 0 : parts == 2 ? TWO[partition] >> i & 1 : THREE[partition] >> 2 * i & 3;
            int one = WEIGHTS[mode[8]][first[i]], two = mode[9] != 0 ? WEIGHTS[mode[9]][second[i]] : one, pixel = 0;
            for (int c = 0; c < 4; ++c) {
                int w = c < 3 != swap ? one : two;
                int target = rotation == 0 ? c : c == 3 ? rotation - 1 : c == rotation - 1 ? 3 : c;
                pixel |= (ends[part * 2][c] * (64 - w) + ends[part * 2 + 1][c] * w + 32 >> 6) << 8 * target;
            }
            pixels[i] = pixel;
        }
    }

    private static int digit(String digits, int i) { return Character.digit(digits.charAt(i), 16); }
}
