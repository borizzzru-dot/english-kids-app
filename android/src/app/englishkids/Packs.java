package app.englishkids;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Чтение голосовых пакетов (ZIP с записями). На диск ничего не распаковывается. */
final class Packs {
    static final int MAX_CLIP = 5 << 20;

    static String norm(String s) {
        s = s.toLowerCase(Locale.ROOT).replace('’', '\'').replace('ё', 'е');
        return s.replaceAll("[^\\p{L}\\p{N}']+", " ").trim();
    }

    static String mime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".wav")) return "audio/wav";
        if (n.endsWith(".ogg")) return "audio/ogg";
        if (n.endsWith(".m4a")) return "audio/mp4";
        return null;
    }

    static byte[] readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (out.size() + n > limit) throw new IOException("файл слишком большой");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** Все файлы встроенного пакета (небольшого) в память. */
    static Map<String, byte[]> loadAll(InputStream src) throws IOException {
        Map<String, byte[]> files = new HashMap<String, byte[]>();
        try (ZipInputStream z = new ZipInputStream(src)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) files.put(e.getName(), readAll(z, MAX_CLIP));
        }
        return files;
    }

    /** Фраза -> имя файла, когда в пакете нет pack.json: имя файла и есть фраза. */
    static Map<String, String> byNames(ZipFile z) {
        Map<String, String> m = new HashMap<String, String>();
        Enumeration<? extends ZipEntry> en = z.entries();
        while (en.hasMoreElements()) {
            String full = en.nextElement().getName();
            if (mime(full) == null) continue;
            String base = full.substring(full.lastIndexOf('/') + 1);
            String key = norm(base.substring(0, base.lastIndexOf('.')));
            if (!key.isEmpty()) m.put(key, full);
        }
        return m;
    }
}
