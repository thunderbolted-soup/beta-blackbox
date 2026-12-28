package blackbox.core;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Growing byte buffer. Records are framed as [type u8][length i32][payload] so that unknown types can be skipped. */
public final class Buf {
    byte[] data;
    int size;
    private int recordStart;

    public Buf(int capacity) {
        data = new byte[capacity];
    }

    Buf(byte[] data) {
        this.data = data;
        this.size = data.length;
    }

    public void begin(int type) {
        u8(type);
        recordStart = size;
        i32(0);
    }

    public void end() {
        int length = size - recordStart - 4;
        put32(recordStart, length);
    }

    /** Drops a record that failed half way. */
    void rollback(int size) {
        this.size = size;
    }

    void clear() {
        size = 0;
    }

    private void room(int bytes) {
        if (size + bytes > data.length) {
            data = Arrays.copyOf(data, Math.max(data.length * 2, size + bytes));
        }
    }

    public void u8(int v) {
        room(1);
        data[size++] = (byte) v;
    }

    public void bool(boolean v) {
        u8(v ? 1 : 0);
    }

    public void i32(int v) {
        room(4);
        put32(size, v);
        size += 4;
    }

    private void put32(int at, int v) {
        data[at] = (byte) (v >>> 24);
        data[at + 1] = (byte) (v >>> 16);
        data[at + 2] = (byte) (v >>> 8);
        data[at + 3] = (byte) v;
    }

    public void i64(long v) {
        i32((int) (v >>> 32));
        i32((int) v);
    }

    public void f32(float v) {
        i32(Float.floatToRawIntBits(v));
    }

    public void f64(double v) {
        i64(Double.doubleToRawLongBits(v));
    }

    /** Seven bits a byte, small numbers in one. Not for numbers below zero. */
    void varint(int v) {
        while ((v & ~127) != 0) {
            u8(v & 127 | 128);
            v >>>= 7;
        }
        u8(v);
    }

    /** The same for any number: the small ones of both signs come first. */
    void zigzag(long v) {
        v = v << 1 ^ v >> 63;
        while ((v & ~127L) != 0) {
            u8((int) v & 127 | 128);
            v >>>= 7;
        }
        u8((int) v);
    }

    /** How many bytes it takes without the zeros in front, and those bytes. */
    void xor(long v) {
        int bytes = (64 - Long.numberOfLeadingZeros(v) + 7) / 8;
        room(9);
        data[size++] = (byte) bytes;
        for (int i = bytes - 1; i >= 0; i--) data[size++] = (byte) (v >>> i * 8);
    }

    public void str(String v) {
        byte[] utf = v.getBytes(StandardCharsets.UTF_8);
        i32(utf.length);
        room(utf.length);
        System.arraycopy(utf, 0, data, size, utf.length);
        size += utf.length;
    }

    void bytes(byte[] from, int start, int length) {
        room(length);
        System.arraycopy(from, start, data, size, length);
        size += length;
    }

    /** Reading side. */
    static final class In {
        final byte[] data;
        int at;
        int end;

        In(byte[] data, int at, int end) {
            this.data = data;
            this.at = at;
            this.end = end;
        }

        int u8() {
            if (at >= end) throw new IllegalStateException("record is shorter than expected");
            return data[at++] & 255;
        }

        boolean bool() {
            return u8() != 0;
        }

        int i32() {
            return u8() << 24 | u8() << 16 | u8() << 8 | u8();
        }

        long i64() {
            return (long) i32() << 32 | i32() & 0xFFFFFFFFL;
        }

        int varint() {
            int v = 0;
            for (int shift = 0; ; shift += 7) {
                int b = u8();
                v |= (b & 127) << shift;
                if (b < 128) return v;
                if (shift > 28) throw new IllegalStateException("bad number");
            }
        }

        long zigzag() {
            long v = 0;
            for (int shift = 0; ; shift += 7) {
                int b = u8();
                v |= (long) (b & 127) << shift;
                if (b < 128) return v >>> 1 ^ -(v & 1);
                if (shift > 56) throw new IllegalStateException("bad number");
            }
        }

        long xor() {
            long v = 0;
            for (int n = u8(); n > 0; n--) v = v << 8 | u8();
            return v;
        }

        float f32() {
            return Float.intBitsToFloat(i32());
        }

        double f64() {
            return Double.longBitsToDouble(i64());
        }

        String str() {
            int length = i32();
            if (length < 0 || at + length > end) throw new IllegalStateException("bad string length");
            String s = new String(data, at, length, StandardCharsets.UTF_8);
            at += length;
            return s;
        }
    }
}
