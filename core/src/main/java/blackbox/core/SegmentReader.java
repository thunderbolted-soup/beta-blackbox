package blackbox.core;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Inflater;

/**
 * A segment block by block: never more than one of them is in memory, however long the recording is. For the writer, who
 * must not take the memory of the game; {@link Recording} reads a segment at once. Damage is reported in the same words.
 */
final class SegmentReader implements Closeable {
    private final String name;
    private final DataInputStream in;
    private final List<String> problems;
    private long at, left;
    private boolean broken;
    Map<String, Object> head;
    /** As far as they are known in the block that was read last. */
    final List<String> names = new ArrayList<>();
    private Buf.In block;

    SegmentReader(Path file, List<String> problems) throws IOException {
        this(file.getFileName().toString(), Files.newInputStream(file), Files.size(file), problems);
    }

    SegmentReader(String name, InputStream from, long length, List<String> problems) throws IOException {
        this.name = name;
        this.in = new DataInputStream(new java.io.BufferedInputStream(from, 1 << 16));
        this.problems = problems;
        this.left = length;
        try {
            int magic = in.readInt(), version = in.readInt(), size = in.readInt();
            if (magic != Format.MAGIC || size < 0 || size > length) throw new IllegalStateException();
            head = Json.object(new String(bytes(size), StandardCharsets.UTF_8));
            broken = version > Format.VERSION;
            passed(12 + size);
        } catch (RuntimeException | EOFException e) {
            problems.add(name + ": broken header");
            broken = true;
        }
    }

    private byte[] bytes(int size) throws IOException {
        byte[] b = new byte[size];
        in.readFully(b);
        return b;
    }

    private void passed(long bytes) {
        at += bytes;
        left -= bytes;
    }

    /** The next record that is not a chunk or its light, from behind its length on, or null at the end. Names are taken note of and not given. */
    Buf.In next() throws IOException {
        while (true) {
            while (block != null && block.at < block.end) {
                type = block.u8();
                int length = block.i32();
                Buf.In record = new Buf.In(block.data, block.at, block.at + length);
                block.at += length;
                if (type == Format.BODY || type == Format.PACKED) continue;
                if (type != Format.NAMES) return record;
                int first = record.i32();
                while (names.size() > first) names.remove(names.size() - 1);
                while (names.size() < first) names.add("?" + names.size());
                for (int n = record.i32(); n > 0; n--) names.add(record.str());
            }
            if (!read()) return null;
        }
    }

    /** Of the record that {@link #next} gave. */
    int type;

    private boolean read() throws IOException {
        block = null;
        while (!broken && left > 0) {
            long start = at;
            if (left < 12) return cut(start);
            int raw = in.readInt(), packed = in.readInt(), crc = in.readInt();
            passed(12);
            if (packed < 0 || raw < 0 || packed > left) return cut(start);
            byte[] data;
            try {
                data = bytes(packed);
            } catch (EOFException e) {
                return cut(start);
            }
            passed(packed);
            CRC32 real = new CRC32();
            real.update(data, 0, packed);
            if ((int) real.getValue() != crc) {
                problems.add(name + ": damaged block at byte " + start + ", skipped");
                continue;
            }
            Inflater inflater = new Inflater();
            try {
                inflater.setInput(data);
                byte[] first = new byte[1];
                // blocks of chunks have nothing else in them, and they are most of a flight
                if (raw == 0 || inflater.inflate(first) == 1 && (first[0] == Format.BODY || first[0] == Format.PACKED)) continue;
                byte[] bytes = new byte[raw];
                bytes[0] = first[0];
                int got = 1;
                while (got < raw && !inflater.finished()) got += inflater.inflate(bytes, got, raw - got);
                block = new Buf.In(bytes, 0, raw);
                return true;
            } catch (java.util.zip.DataFormatException e) {
                problems.add(name + ": unreadable block at byte " + start + ": " + e);
                broken = true;
            } finally {
                inflater.end();
            }
        }
        return false;
    }

    private boolean cut(long start) {
        problems.add(name + ": the last block is cut off at byte " + start + ", the game was probably killed");
        broken = true;
        return false;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
