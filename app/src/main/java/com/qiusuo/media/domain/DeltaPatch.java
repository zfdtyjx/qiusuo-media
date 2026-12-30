package com.qiusuo.media.domain;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 省流量差分更新（纯 Java，不依赖 Android）。
 *
 * 思路对标华为应用市场的“省流量更新”：发布端对比旧安装包和新安装包，
 * 只把旧包里没有的新数据块打成补丁；客户端下载补丁后，用本机已装旧包 +
 * 补丁在本地合成新包，再按完整包流程校验大小、SHA-256 和签名后安装。
 *
 * 实现采用内容定义分块（Gear CDC）+ SHA-256 索引：
 *  - 同样的内容即使在文件里位置变了，也能被切成同样的块并被旧包命中；
 *  - 新包里有、旧包里没有的块按顺序追加在补丁文件尾部；
 *  - 客户端只允许用“旧包 + 补丁”合成，任何块越界、哈希不符、总大小不符都会失败；
 *  - 失败时调用方必须回退下载完整包，绝不安装未校验通过的文件。
 *
 * 补丁文件格式（大端）：
 *   magic[8] = "OSDLTA01"
 *   int formatVersion = 1
 *   long oldSize, long newSize, long patchDataSize, long chunkCount
 *   byte[32] oldSha256, byte[32] newSha256, byte[32] patchDataSha256
 *   之后是 chunkCount 条记录：byte source(0=旧包,1=补丁), long offset, int length, byte[32] sha256
 *   最后是 patchDataSize 字节的新数据块拼接。
 *
 * 命令行：
 *   java ... DeltaPatch make  old.apk new.apk out.osdelta
 *   java ... DeltaPatch apply old.apk patch.osdelta out-new.apk
 *   java ... DeltaPatch hash  file
 */
public final class DeltaPatch {
    private DeltaPatch() { }

    private static final byte[] MAGIC = new byte[]{
            'O', 'S', 'D', 'L', 'T', 'A', '0', '1'
    };
    public static final int FORMAT_VERSION = 1;
    public static final int HASH_LEN = 32;
    public static final int MIN_CHUNK = 16 * 1024;
    public static final int MAX_CHUNK = 256 * 1024;
    public static final long MAX_CHUNKS = 4_000_000L;

    // 16 个置位位，平均约 64KB 出现一个切点；切点完全由内容决定，不随插入/删除后的位置变化。
    private static final long CDC_MASK = 0x0000F0F0F0F00000L;
    private static final int HEADER_SIZE = 8 + 4 + 8 * 4 + HASH_LEN * 3;
    private static final int ENTRY_SIZE = 1 + 8 + 4 + HASH_LEN;

    private static final long[] GEAR = buildGearTable();

    public static final class Result {
        public final long oldSize;
        public final long newSize;
        public final long deltaSize;
        public final long patchDataSize;
        public final int chunkCount;
        public final int reusedChunks;

        Result(long oldSize, long newSize, long deltaSize, long patchDataSize,
               int chunkCount, int reusedChunks) {
            this.oldSize = oldSize;
            this.newSize = newSize;
            this.deltaSize = deltaSize;
            this.patchDataSize = patchDataSize;
            this.chunkCount = chunkCount;
            this.reusedChunks = reusedChunks;
        }
    }

    private static final class Chunk {
        final long offset;
        final int length;
        final byte[] hash;

        Chunk(long offset, int length, byte[] hash) {
            this.offset = offset;
            this.length = length;
            this.hash = hash;
        }
    }

    private static final class Entry {
        final byte source;
        final long offset;
        final int length;
        final byte[] hash;

        Entry(byte source, long offset, int length, byte[] hash) {
            this.source = source;
            this.offset = offset;
            this.length = length;
            this.hash = hash;
        }
    }

    private interface ChunkSink {
        void onChunk(byte[] buf, int len, long offset, byte[] hash) throws IOException;
    }

    private static final class Header {
        long oldSize;
        long newSize;
        long patchDataSize;
        long chunkCount;
        byte[] oldSha;
        byte[] newSha;
        byte[] patchDataSha;
    }

    /** 生成 oldFile -> newFile 的差分补丁，并在返回前自动回放校验一次。 */
    public static Result create(File oldFile, File newFile, File deltaFile) throws IOException {
        requireFile(oldFile, "旧文件");
        requireFile(newFile, "新文件");
        ensureDistinct(deltaFile, oldFile);
        ensureDistinct(deltaFile, newFile);
        File parent = deltaFile.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("无法创建输出目录：" + parent);
        }

        final long oldSize = oldFile.length();
        final long newSize = newFile.length();
        final byte[] oldSha = sha256(oldFile);
        final byte[] newSha = sha256(newFile);

        final Map<String, Chunk> oldChunks = new HashMap<String, Chunk>();
        walkChunks(oldFile, new ChunkSink() {
            @Override public void onChunk(byte[] buf, int len, long offset, byte[] hash) {
                String key = keyOf(hash, len);
                if (!oldChunks.containsKey(key)) {
                    oldChunks.put(key, new Chunk(offset, len, hash));
                }
            }
        });

        File patchData = File.createTempFile("osdelta-", ".data", parent);
        final List<Entry> entries = new ArrayList<Entry>();
        final long[] patchDataSize = new long[]{0L};
        final int[] reused = new int[]{0};
        try {
            final BufferedOutputStream dataOut = new BufferedOutputStream(new FileOutputStream(patchData), 64 * 1024);
            try {
                walkChunks(newFile, new ChunkSink() {
                    @Override public void onChunk(byte[] buf, int len, long offset, byte[] hash) throws IOException {
                        Chunk hit = oldChunks.get(keyOf(hash, len));
                        if (hit != null && hit.length == len) {
                            entries.add(new Entry((byte) 0, hit.offset, len, hash));
                            reused[0]++;
                        } else {
                            entries.add(new Entry((byte) 1, patchDataSize[0], len, hash));
                            dataOut.write(buf, 0, len);
                            patchDataSize[0] += len;
                        }
                    }
                });
            } finally {
                dataOut.close();
            }

            byte[] patchSha = sha256(patchData);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(deltaFile), 64 * 1024));
            try {
                out.write(MAGIC);
                out.writeInt(FORMAT_VERSION);
                out.writeLong(oldSize);
                out.writeLong(newSize);
                out.writeLong(patchDataSize[0]);
                out.writeLong(entries.size());
                out.write(oldSha);
                out.write(newSha);
                out.write(patchSha);
                for (Entry e : entries) {
                    out.writeByte(e.source);
                    out.writeLong(e.offset);
                    out.writeInt(e.length);
                    out.write(e.hash);
                }
            } finally {
                out.close();
            }

            // 把新数据块追加到补丁文件尾部。
            BufferedOutputStream tail = new BufferedOutputStream(new FileOutputStream(deltaFile, true), 64 * 1024);
            InputStream in = new BufferedInputStream(new FileInputStream(patchData), 64 * 1024);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) tail.write(buf, 0, n);
            } finally {
                try { in.close(); } finally { tail.close(); }
            }

            Result result = new Result(oldSize, newSize, deltaFile.length(), patchDataSize[0],
                    entries.size(), reused[0]);

            // 自检：用刚生成的补丁回放一遍，结果必须与新文件字节级一致。
            File check = File.createTempFile("osdelta-check-", ".bin", parent);
            try {
                apply(oldFile, deltaFile, check);
                if (check.length() != newSize || !MessageDigest.isEqual(sha256(check), newSha)) {
                    throw new IOException("补丁自检失败：合成结果与新文件不一致");
                }
            } finally {
                if (check.exists()) check.delete();
            }
            return result;
        } catch (IOException e) {
            if (deltaFile.exists()) deltaFile.delete();
            throw e;
        } finally {
            if (patchData.exists()) patchData.delete();
        }
    }

    /**
     * 用旧文件 + 补丁合成新文件。输出必须传临时路径；校验失败会删除该输出文件。
     * 全部校验通过返回后，调用方仍需核对输出大小和 SHA-256 与 version.json 一致。
     */
    public static void apply(File oldFile, File deltaFile, File outFile) throws IOException {
        requireFile(oldFile, "旧文件");
        requireFile(deltaFile, "补丁文件");
        ensureDistinct(outFile, oldFile);
        ensureDistinct(outFile, deltaFile);
        File parent = outFile.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("无法创建输出目录：" + parent);
        }

        Header h;
        List<Entry> entries = new ArrayList<Entry>();
        DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(deltaFile), 64 * 1024));
        try {
            h = readHeader(in);
            long expectedLength = HEADER_SIZE + h.chunkCount * (long) ENTRY_SIZE + h.patchDataSize;
            if (expectedLength != deltaFile.length()) {
                throw new IOException("补丁文件长度不符：期望 " + expectedLength + "，实际 " + deltaFile.length());
            }
            if (oldFile.length() != h.oldSize) {
                throw new IOException("旧包大小不符，不能使用该补丁");
            }
            if (!MessageDigest.isEqual(sha256(oldFile), h.oldSha)) {
                throw new IOException("旧包 SHA-256 与补丁不匹配，不能使用该补丁");
            }

            long total = 0;
            for (long i = 0; i < h.chunkCount; i++) {
                byte source = in.readByte();
                long offset = in.readLong();
                int len = in.readInt();
                byte[] hash = new byte[HASH_LEN];
                in.readFully(hash);
                if (source != 0 && source != 1) throw new IOException("补丁块来源非法");
                if (len <= 0 || len > MAX_CHUNK) throw new IOException("补丁块长度非法：" + len);
                long limit = source == 0 ? h.oldSize : h.patchDataSize;
                if (offset < 0 || offset > limit - len) throw new IOException("补丁块越界");
                total += len;
                if (total > h.newSize) throw new IOException("补丁块总长度超过新包大小");
                entries.add(new Entry(source, offset, len, hash));
            }
            if (total != h.newSize) throw new IOException("补丁块总长度与新包大小不符");
        } finally {
            in.close();
        }

        // 校验补丁尾部新数据块的整体 SHA-256。
        long tableEnd = HEADER_SIZE + h.chunkCount * (long) ENTRY_SIZE;
        RandomAccessFile deltaRaf = new RandomAccessFile(deltaFile, "r");
        try {
            deltaRaf.seek(tableEnd);
            MessageDigest pd = newDigest();
            byte[] buf = new byte[64 * 1024];
            long left = h.patchDataSize;
            while (left > 0) {
                int n = deltaRaf.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new IOException("补丁数据不完整");
                pd.update(buf, 0, n);
                left -= n;
            }
            if (!MessageDigest.isEqual(pd.digest(), h.patchDataSha)) {
                throw new IOException("补丁数据校验失败");
            }
        } finally {
            deltaRaf.close();
        }

        boolean ok = false;
        BufferedOutputStream out = null;
        RandomAccessFile oldRaf = null;
        RandomAccessFile patchRaf = null;
        try {
            out = new BufferedOutputStream(new FileOutputStream(outFile), 64 * 1024);
            oldRaf = new RandomAccessFile(oldFile, "r");
            patchRaf = new RandomAccessFile(deltaFile, "r");
            MessageDigest nd = newDigest();
            byte[] buf = new byte[MAX_CHUNK];
            long written = 0;
            for (Entry e : entries) {
                RandomAccessFile src = e.source == 0 ? oldRaf : patchRaf;
                long pos = e.source == 0 ? e.offset : tableEnd + e.offset;
                src.seek(pos);
                src.readFully(buf, 0, e.length);
                if (!MessageDigest.isEqual(sha256(buf, 0, e.length), e.hash)) {
                    throw new IOException("补丁块校验失败（来源 " + e.source + "，偏移 " + e.offset + "）");
                }
                out.write(buf, 0, e.length);
                nd.update(buf, 0, e.length);
                written += e.length;
            }
            out.flush();
            if (written != h.newSize) throw new IOException("合成文件大小不符");
            if (!MessageDigest.isEqual(nd.digest(), h.newSha)) {
                throw new IOException("合成文件 SHA-256 校验失败");
            }
            ok = true;
        } finally {
            if (oldRaf != null) try { oldRaf.close(); } catch (IOException ignore) { }
            if (patchRaf != null) try { patchRaf.close(); } catch (IOException ignore) { }
            if (out != null) try { out.close(); } catch (IOException ignore) { }
            if (!ok && outFile.exists()) outFile.delete();
        }
    }

    private static MessageDigest newDigest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 不可用：" + e.getMessage());
        }
    }

    private static Header readHeader(DataInputStream in) throws IOException {
        byte[] magic = new byte[8];
        in.readFully(magic);
        for (int i = 0; i < 8; i++) {
            if (magic[i] != MAGIC[i]) throw new IOException("不是有效的 OpenStove 差分补丁");
        }
        int ver = in.readInt();
        if (ver != FORMAT_VERSION) throw new IOException("不支持的补丁格式版本：" + ver);
        Header h = new Header();
        h.oldSize = in.readLong();
        h.newSize = in.readLong();
        h.patchDataSize = in.readLong();
        h.chunkCount = in.readLong();
        if (h.oldSize < 0 || h.newSize < 0 || h.patchDataSize < 0
                || h.chunkCount < 0 || h.chunkCount > MAX_CHUNKS) {
            throw new IOException("补丁头字段非法");
        }
        h.oldSha = new byte[HASH_LEN];
        h.newSha = new byte[HASH_LEN];
        h.patchDataSha = new byte[HASH_LEN];
        in.readFully(h.oldSha);
        in.readFully(h.newSha);
        in.readFully(h.patchDataSha);
        return h;
    }

    private static void walkChunks(File file, ChunkSink sink) throws IOException {
        InputStream in = new BufferedInputStream(new FileInputStream(file), 64 * 1024);
        try {
            byte[] buf = new byte[MAX_CHUNK];
            byte[] inBuf = new byte[64 * 1024];
            int len = 0;
            long offset = 0;
            long hash = 0;
            int n;
            while ((n = in.read(inBuf)) > 0) {
                for (int i = 0; i < n; i++) {
                    byte b = inBuf[i];
                    buf[len++] = b;
                    hash = (hash << 1) + GEAR[b & 0xff];
                    if (len >= MIN_CHUNK && (len >= MAX_CHUNK || (hash & CDC_MASK) == 0)) {
                        sink.onChunk(buf, len, offset, sha256(buf, 0, len));
                        offset += len;
                        len = 0;
                        hash = 0;
                    }
                }
            }
            if (len > 0) {
                sink.onChunk(buf, len, offset, sha256(buf, 0, len));
            }
        } finally {
            in.close();
        }
    }

    private static String keyOf(byte[] hash, int len) {
        return hex(hash) + ":" + len;
    }

    private static void requireFile(File f, String name) throws IOException {
        if (f == null || !f.isFile()) throw new IOException(name + "不存在：" + f);
    }

    private static void ensureDistinct(File... files) throws IOException {
        for (int i = 0; i < files.length; i++) {
            if (files[i] == null) continue;
            String ci = files[i].getCanonicalPath();
            for (int j = i + 1; j < files.length; j++) {
                if (files[j] == null) continue;
                if (ci.equals(files[j].getCanonicalPath())) {
                    throw new IOException("输入文件和输出文件不能是同一个：" + files[i]);
                }
            }
        }
    }

    public static byte[] sha256(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new BufferedInputStream(new FileInputStream(file), 64 * 1024);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            } finally {
                in.close();
            }
            return md.digest();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("SHA-256 不可用：" + e.getMessage());
        }
    }

    private static byte[] sha256(byte[] buf, int off, int len) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(buf, off, len);
            return md.digest();
        } catch (Exception e) {
            throw new IOException("SHA-256 不可用：" + e.getMessage());
        }
    }

    public static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xff;
            out[i * 2] = digits[v >>> 4];
            out[i * 2 + 1] = digits[v & 0x0f];
        }
        return new String(out);
    }

    private static long[] buildGearTable() {
        long[] table = new long[256];
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < 256; i++) {
                byte[] h = md.digest(("OpenStoveDeltaGear-v1:" + i).getBytes("US-ASCII"));
                long v = 0L;
                for (int j = 0; j < 8; j++) v = (v << 8) | (h[j] & 0xffL);
                table[i] = v;
            }
        } catch (Exception e) {
            throw new IllegalStateException("无法初始化 CDC 表", e);
        }
        return table;
    }

    public static void main(String[] args) {
        try {
            if (args.length == 3 && "hash".equals(args[0])) {
                System.out.println(hex(sha256(new File(args[1]))));
                return;
            }
            if (args.length == 4 && "make".equals(args[0])) {
                Result r = create(new File(args[1]), new File(args[2]), new File(args[3]));
                System.out.println("oldSize=" + r.oldSize);
                System.out.println("newSize=" + r.newSize);
                System.out.println("deltaSize=" + r.deltaSize);
                System.out.println("patchDataSize=" + r.patchDataSize);
                System.out.println("chunks=" + r.chunkCount + " reused=" + r.reusedChunks);
                if (r.newSize > 0) {
                    System.out.println("saving=" + String.format("%.1f%%",
                            100.0 * (r.newSize - r.deltaSize) / r.newSize));
                }
                return;
            }
            if (args.length == 4 && "apply".equals(args[0])) {
                apply(new File(args[1]), new File(args[2]), new File(args[3]));
                System.out.println("OK " + hex(sha256(new File(args[3]))) + " " + new File(args[3]).length());
                return;
            }
            System.err.println("用法：DeltaPatch make <old> <new> <out.delta> | apply <old> <delta> <out> | hash <file>");
            System.exit(2);
        } catch (Exception e) {
            System.err.println("失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            System.exit(1);
        }
    }
}
