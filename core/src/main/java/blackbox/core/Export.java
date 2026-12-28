package blackbox.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Makes a moment whole: one file with everything that lies beside it, for somebody who does not have the folder. */
public final class Export {
    private Export() {
    }

    /** How much of a moment lies beside it, shared with others, in bytes; 0 when it is whole, or when nothing of it is there. */
    public static long beside(Path moment) {
        long sum = 0;
        try {
            for (Path p : Moments.needs(moment)) if (Files.exists(p)) sum += Files.size(p);
        } catch (IOException ignored) { // whoever opens it will be told
        }
        return sum;
    }

    /**
     * @param to must not be there yet
     * @return pieces that are missing: then they are missing in the new file too, and it says so
     */
    public static List<String> whole(Path from, Path to) throws IOException {
        List<String> missing = new ArrayList<>();
        Path part = to.resolveSibling(to.getFileName() + ".part");
        try (ZipFile zip = new ZipFile(from.toFile())) {
            ZipEntry m = zip.getEntry(Recording.MANIFEST);
            Map<String, Object> manifest = m == null ? null : Json.object(new String(Recording.all(zip.getInputStream(m)), StandardCharsets.UTF_8));
            Set<Path> beside = Shared.files(from, manifest);
            List<Path> there = new ArrayList<>();
            for (Path p : beside) {
                if (Files.isReadable(p)) there.add(p);
                else missing.add(p.getFileName().toString());
            }
            if (manifest != null && !beside.isEmpty()) {
                manifest.remove("shared");
                if (!missing.isEmpty()) {
                    List<Object> problems = new ArrayList<>();
                    if (manifest.get("problems") instanceof List) problems.addAll((List<?>) manifest.get("problems"));
                    problems.add("pieces that were missing when the file was made whole: " + String.join(" ", missing));
                    manifest.put("problems", problems);
                }
            }
            Shared.write(part, out -> {
                ZipOutputStream whole = new ZipOutputStream(out);
                for (ZipEntry e : Collections.list(zip.entries())) {
                    boolean packed = e.getName().endsWith(".bbs") || e.getName().endsWith(".png") || e.getName().endsWith(".jpg");
                    whole.setLevel(packed ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
                    whole.putNextEntry(new ZipEntry(e.getName()));
                    if (manifest != null && e.getName().equals(Recording.MANIFEST)) whole.write(Json.write(manifest).getBytes(StandardCharsets.UTF_8));
                    else try (InputStream in = zip.getInputStream(e)) {
                        copy(in, whole);
                    }
                    whole.closeEntry();
                }
                whole.setLevel(Deflater.NO_COMPRESSION);
                for (Path p : there) {
                    whole.putNextEntry(new ZipEntry("segments/" + p.getFileName()));
                    Files.copy(p, whole);
                    whole.closeEntry();
                }
                whole.finish();
            });
            Files.move(part, to, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(part);
        }
        return missing;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] some = new byte[64 << 10];
        for (int n; (n = in.read(some)) > 0; ) out.write(some, 0, n);
    }
}
