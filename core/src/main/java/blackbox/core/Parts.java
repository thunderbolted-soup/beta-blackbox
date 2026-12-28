package blackbox.core;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The files a recording is made of, in the order they are to be read: those in the .bbx and those beside it, or a live folder. */
final class Parts implements Closeable {
    final class Part {
        /** As it is called inside: "segments/seg-000012.bbs", or in a live folder without the first word. */
        final String name;
        private final ZipEntry inside;
        private final Path beside;

        private Part(String name, ZipEntry inside, Path beside) {
            this.name = name;
            this.inside = inside;
            this.beside = beside;
        }

        private InputStream open() throws IOException {
            return inside != null ? zip.getInputStream(inside) : Files.newInputStream(beside);
        }

        byte[] all() throws IOException {
            return inside != null ? Recording.all(open()) : Files.readAllBytes(beside);
        }

        /** One of its blocks, from its size on. */
        byte[] block(int at) throws IOException {
            try (InputStream in = open()) {
                for (long left = at; left > 0; ) {
                    long n = in.skip(left);
                    if (n <= 0) throw new java.io.EOFException(name);
                    left -= n;
                }
                java.io.DataInputStream data = new java.io.DataInputStream(in);
                byte[] head = new byte[12];
                data.readFully(head);
                byte[] all = java.util.Arrays.copyOf(head, 12 + new Buf.In(head, 4, 8).i32());
                data.readFully(all, 12, all.length - 12);
                return all;
            }
        }

        long size() {
            try {
                return inside != null ? inside.getSize() : Files.size(beside);
            } catch (IOException e) {
                return 0;
            }
        }

        String trouble(IOException e) {
            return inside != null ? name + ": cannot be unpacked, skipped: " + e.getMessage()
                    : beside.getParent().getFileName() + "/" + beside.getFileName() + " cannot be read, and the world after it can be wrong: " + e;
        }
    }

    final List<Part> all = new ArrayList<>();
    private ZipFile zip;

    /** @param r gets the manifest, the names of the pictures and what is wrong */
    static Parts of(Path path, Recording r) throws IOException {
        Parts p = new Parts();
        if (Files.isDirectory(path)) {
            List<Path> files = new ArrayList<>(Writer.list(path, "seg-*.bbs"));
            Path base = Writer.base(path, files);
            if (Files.exists(base)) files.add(0, base);
            for (Path f : files) p.all.add(p.new Part(f.getFileName().toString(), null, f));
            return p;
        }
        p.zip = new ZipFile(path.toFile());
        try {
            for (ZipEntry e : Collections.list(p.zip.entries())) {
                if (e.getName().startsWith("segments/")) p.all.add(p.new Part(e.getName(), e, null));
                if (e.getName().startsWith("screens/")) r.screens.add(e.getName());
            }
            ZipEntry m = p.zip.getEntry(Recording.MANIFEST);
            if (m == null) r.problems.add("manifest.json is missing");
            else r.manifest = Json.object(new String(Recording.all(p.zip.getInputStream(m)), StandardCharsets.UTF_8));
            for (Map.Entry<String, Path> b : r.beside(path).entrySet()) p.all.add(p.new Part(b.getKey(), null, b.getValue()));
            p.all.sort(Comparator.comparing((Part x) -> x.name).thenComparing(x -> x.inside == null));
            return p;
        } catch (IOException | RuntimeException e) {
            p.close();
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        if (zip != null) zip.close();
    }
}
