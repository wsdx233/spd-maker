package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.WeaponSpec;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Presentation data only: received packs are never evaluated, installed, or written to disk. */
public final class LuaRoomPacks {
    public static final int MAX_PACKS = 64;
    public static final int MAX_TRANSFER_BYTES = 64 * 1024 * 1024;
    // Separate channel for legacy API weapons not already represented in a mod pack.
    public static final String WEAPON_TEXTURES = "@weapon-textures";
    private static final int MAX_TEXTURES = 2048;
    static final int MAX_ITEM_TEXTURES = MAX_TEXTURES;
    private static final int MAX_EXPANDED_BYTES = 64 * 1024 * 1024;
    private static final long MAX_TEXTURE_PIXELS = 64L * 1024 * 1024;
    private static final int MAX_PACK_ID = 64;
    private static final int MAX_ITEM_ID = 193;
    private static final int MAX_ASSET_PATH = 1024;
    private static final int MAX_ASSET_KEY = MAX_PACK_ID + 1 + MAX_ASSET_PATH;
    private static final int PNG_HEADER = 33;
    private static final String ASSET_PREFIX = "@asset:";
    // First ZIP entry: UTF pack ID, u16 image count, int byte length per image, then two
    // u16-counted UTF key -> u16 image ordinal tables (item IDs and generic asset paths).
    // Each subsequent png/<ordinal>.png entry is stored once, even if both tables reference it.
    private static final String INDEX = "index";
    // Count fields, ZIP entry sizes, and both UTF indexes (modified UTF-8 uses up to 3 bytes per char).
    private static final int MAX_INDEX_BYTES = 8 + 3 * MAX_PACK_ID
            + MAX_TEXTURES * (12 + 3 * (MAX_ITEM_ID + MAX_ASSET_KEY));

    private LuaRoomPacks() { }

    public static final class Archive {
        public final String id;
        /** Read-only snapshot for the duration of a room. */
        public final byte[] bytes;

        Archive(String id, byte[] bytes) {
            this.id = id;
            this.bytes = bytes;
        }
    }

    /** Accumulates across the packs of one transfer; use from one validation at a time. */
    public static final class Budget {
        private int bytes;
        private long pixels;
        private int textures;
        private int items;
        private int assets;

        private int remainingBytes() {
            return MAX_EXPANDED_BYTES - bytes;
        }

        private void check(int textures, int items, int assets) throws IOException {
            if (textures > MAX_TEXTURES - this.textures || items > MAX_ITEM_TEXTURES - this.items
                    || assets > MAX_TEXTURES - this.assets) {
                throw new IOException("Room texture count budget exceeded");
            }
        }

        private void add(int bytes, long pixels, int textures, int items, int assets) {
            this.bytes += bytes;
            this.pixels += pixels;
            this.textures += textures;
            this.items += items;
            this.assets += assets;
        }
    }

    public static boolean isPackId(String id) {
        return WEAPON_TEXTURES.equals(id) || id != null && id.length() <= MAX_PACK_ID && Names.isModId(id);
    }

    /** Internal receive-map key, disjoint from every qualified content ID. */
    public static String assetKey(String qualifiedPath) {
        return ASSET_PREFIX + qualifiedPath;
    }

    /** Extract an asset path from a receive-map key, or null for an item ID. */
    public static String assetPath(String key) {
        return key.startsWith(ASSET_PREFIX) ? key.substring(ASSET_PREFIX.length()) : null;
    }

    static Archive weaponTextures(Set<String> sharedItems, Budget budget) throws IOException {
        Map<String, byte[]> items = new LinkedHashMap<>();
        Map<String, byte[]> byPath = new LinkedHashMap<>();
        byte[] chunk = new byte[8192];
        int remaining = budget.remainingBytes();
        for (WeaponSpec spec : ModRuntime.weapons()) {
            if (spec.texture == null || sharedItems.contains(spec.id)) continue;
            byte[] png = byPath.get(spec.texture);
            budget.check(byPath.size() + (png == null ? 1 : 0), items.size() + 1, 0);
            if (png == null) {
                try (InputStream input = ModRuntime.open(spec.texture)) {
                    png = readBounded(input, chunk, remaining);
                }
                remaining -= png.length;
                byPath.put(spec.texture, png);
            }
            items.put(spec.id, png);
        }
        return items.isEmpty() ? null : new Archive(WEAPON_TEXTURES, pack(WEAPON_TEXTURES, items, Map.of(), budget));
    }

    static byte[] pack(String id, Map<String, byte[]> items, Map<String, byte[]> assets) throws IOException {
        return pack(id, items, assets, new Budget());
    }

    /** Encode a snapshot of the PNGs already selected by local, trusted mod code. */
    static byte[] pack(String id, Map<String, byte[]> items, Map<String, byte[]> assets, Budget budget) throws IOException {
        if (!isPackId(id)) throw new IOException("Invalid room pack ID");
        budget.check(0, items.size(), assets.size());
        List<byte[]> images = new ArrayList<>();
        Map<byte[], Integer> ordinals = new IdentityHashMap<>();
        collect(items, images, ordinals);
        collect(assets, images, ordinals);
        budget.check(images.size(), items.size(), assets.size());
        if (images.isEmpty()) throw new IOException("Empty room pack");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        long pixels = 0;
        int expanded;
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.setMethod(ZipEntry.DEFLATED);
            zip.putNextEntry(new ZipEntry(INDEX));
            DataOutputStream index = new DataOutputStream(zip);
            index.writeUTF(id);
            index.writeShort(images.size());
            for (byte[] image : images) index.writeInt(image.length);
            writeIndex(index, id, items, ordinals, false);
            writeIndex(index, id, assets, ordinals, true);
            expanded = index.size();
            if (expanded > budget.remainingBytes()) throw new IOException("Room pack expanded byte budget exceeded");
            zip.closeEntry();
            for (int i = 0; i < images.size(); i++) {
                byte[] image = images.get(i);
                if (image.length > budget.remainingBytes() - expanded) {
                    throw new IOException("Room pack expanded byte budget exceeded");
                }
                expanded += image.length;
                pixels = countPixels(budget, pixels, image);
                zip.putNextEntry(new ZipEntry(imagePath(i)));
                zip.write(image);
                zip.closeEntry();
            }
        }
        if (bytes.size() > MAX_TRANSFER_BYTES) throw new IOException("Room pack transfer byte budget exceeded");
        budget.add(expanded, pixels, images.size(), items.size(), assets.size());
        return bytes.toByteArray();
    }

    private static void collect(Map<String, byte[]> entries, List<byte[]> images, Map<byte[], Integer> ordinals)
            throws IOException {
        for (byte[] image : entries.values()) {
            if (image == null) throw new IOException("Missing room texture");
            if (!ordinals.containsKey(image)) {
                ordinals.put(image, images.size());
                images.add(image);
            }
        }
    }

    private static void writeIndex(DataOutputStream index, String id, Map<String, byte[]> entries,
                                   Map<byte[], Integer> ordinals, boolean asset) throws IOException {
        index.writeShort(entries.size());
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String key = entry.getKey();
            if (asset && key != null && assetPath(key) != null) key = assetPath(key);
            checkKey(id, key, asset);
            index.writeUTF(key);
            index.writeShort(ordinals.get(entry.getValue()));
        }
    }

    /** Decode a single pack in isolation. Room sessions must use the overload with a shared budget. */
    public static Map<String, byte[]> receive(String id, byte[] archive) throws IOException {
        return receive(id, archive, new Budget());
    }

    /** Validate data and resolve aliases to shared byte arrays without constructing a Lua VM. */
    public static Map<String, byte[]> receive(String id, byte[] archive, Budget budget) throws IOException {
        if (!isPackId(id) || archive.length > MAX_TRANSFER_BYTES) throw new IOException("Invalid room pack declaration");
        ByteBuffer directory = ByteBuffer.wrap(archive).order(ByteOrder.LITTLE_ENDIAN);
        int localEnd = localEntriesEnd(directory);
        int directoryCount = directory.getShort(archive.length - 12) & 0xffff;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive, 0, localEnd))) {
            requireEntry(zip, INDEX);
            BoundedIndex indexBytes = new BoundedIndex(zip, Math.min(MAX_INDEX_BYTES, budget.remainingBytes()));
            DataInputStream index = new DataInputStream(indexBytes);
            if (!index.readUTF().equals(id)) throw new IOException("Room pack ID mismatch");
            int imageCount = index.readUnsignedShort();
            budget.check(imageCount, 0, 0);
            if (imageCount == 0 || imageCount + 1 != directoryCount) {
                throw new IOException("Invalid room pack entry count");
            }
            int[] sizes = new int[imageCount];
            int imageBytes = 0;
            for (int i = 0; i < sizes.length; i++) {
                int size = index.readInt();
                if (size < PNG_HEADER || size > budget.remainingBytes() - imageBytes) {
                    throw new IOException("Invalid room PNG length or expanded byte budget exceeded");
                }
                sizes[i] = size;
                imageBytes += size;
            }
            Map<String, Integer> links = new LinkedHashMap<>();
            boolean[] referenced = new boolean[imageCount];
            int items = readIndex(index, id, links, referenced, budget, false);
            int assets = readIndex(index, id, links, referenced, budget, true);
            if (index.read() != -1) throw new IOException("Trailing room pack index data");
            int expanded = indexBytes.count + imageBytes;
            if (expanded > budget.remainingBytes()) throw new IOException("Room pack expanded byte budget exceeded");

            byte[][] images = new byte[imageCount][];
            DataInputStream png = new DataInputStream(zip);
            byte[] header = new byte[PNG_HEADER];
            long pixels = 0;
            for (int i = 0; i < images.length; i++) {
                if (!referenced[i]) throw new IOException("Unreferenced room PNG");
                requireEntry(zip, imagePath(i));
                png.readFully(header);
                pixels = countPixels(budget, pixels, header);
                byte[] image = new byte[sizes[i]];
                System.arraycopy(header, 0, image, 0, PNG_HEADER);
                png.readFully(image, PNG_HEADER, image.length - PNG_HEADER);
                if (png.read() != -1) throw new IOException("Room PNG length mismatch");
                images[i] = image;
            }
            if (zip.getNextEntry() != null) throw new IOException("Unexpected room pack entry");
            Map<String, byte[]> presentation = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> link : links.entrySet()) {
                presentation.put(link.getKey(), images[link.getValue()]);
            }
            budget.add(expanded, pixels, imageCount, items, assets);
            return presentation;
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid room ZIP entry", e);
        }
    }

    private static int readIndex(DataInputStream index, String id, Map<String, Integer> links, boolean[] referenced,
                                 Budget budget, boolean asset) throws IOException {
        int count = index.readUnsignedShort();
        budget.check(0, asset ? 0 : count, asset ? count : 0);
        for (int i = 0; i < count; i++) {
            String key = index.readUTF();
            checkKey(id, key, asset);
            int ordinal = index.readUnsignedShort();
            if (ordinal >= referenced.length || links.putIfAbsent(asset ? assetKey(key) : key, ordinal) != null) {
                throw new IOException("Invalid or duplicate room texture link");
            }
            referenced[ordinal] = true;
        }
        return count;
    }

    private static void checkKey(String id, String key, boolean asset) throws IOException {
        boolean weapons = WEAPON_TEXTURES.equals(id);
        if (key != null && (weapons || key.startsWith(id + ':'))) {
            if (!asset && key.length() <= MAX_ITEM_ID && Names.isQualifiedId(key)) return;
            if (asset && !weapons && key.length() <= MAX_ASSET_KEY && key.endsWith(".png")) {
                String path = key.substring(id.length() + 1);
                if (path.length() <= MAX_ASSET_PATH && Names.isResourcePath(path)) return;
            }
        }
        throw new IOException("Invalid room texture key");
    }

    private static final class BoundedIndex extends FilterInputStream {
        final int limit;
        int count;

        BoundedIndex(InputStream input, int limit) {
            super(input);
            this.limit = limit;
        }

        @Override public int read() throws IOException {
            int value = in.read();
            if (value != -1) consume(1);
            return value;
        }

        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            int n = in.read(bytes, offset, Math.min(length, limit - count + 1));
            if (n != -1) consume(n);
            return n;
        }

        private void consume(int bytes) throws IOException {
            count += bytes;
            if (count > limit) throw new IOException("Room pack expanded byte budget exceeded");
        }
    }

    private static byte[] readBounded(InputStream input, byte[] chunk, int remaining) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int n; (n = input.read(chunk, 0, Math.min(chunk.length, remaining + 1))) != -1;) {
            if (n > remaining) throw new IOException("Room pack expanded byte budget exceeded");
            bytes.write(chunk, 0, n);
            remaining -= n;
        }
        return bytes.toByteArray();
    }

    private static long countPixels(Budget budget, long pixels, byte[] png) throws IOException {
        if (png.length < PNG_HEADER) throw new IOException("Incomplete room PNG");
        ByteBuffer header = ByteBuffer.wrap(png);
        if (header.getLong() != 0x89504e470d0a1a0aL || header.getInt() != 13 || header.getInt() != 0x49484452) {
            throw new IOException("Invalid room PNG header");
        }
        int width = header.getInt(), height = header.getInt();
        if (width < 1 || height < 1 || width > 4096 || height > 4096) {
            throw new IOException("Room PNG dimensions out of range");
        }
        pixels += (long) width * height;
        if (pixels > MAX_TEXTURE_PIXELS - budget.pixels) throw new IOException("Room texture pixel budget exceeded");
        return pixels;
    }

    private static String imagePath(int ordinal) {
        return "png/" + ordinal + ".png";
    }

    private static void requireEntry(ZipInputStream zip, String path) throws IOException {
        ZipEntry entry = zip.getNextEntry();
        if (entry == null || !path.equals(entry.getName()) || entry.getMethod() != ZipEntry.DEFLATED) {
            throw new IOException("Expected deflated room entry: " + path);
        }
    }

    // ZipInputStream alone accepts truncated ZIPs once their local entries are readable.
    // The encoder emits a single-disk ZIP with no comment or ZIP64 records.
    private static int localEntriesEnd(ByteBuffer footer) throws IOException {
        if (footer.limit() < 22) throw new IOException("Incomplete room ZIP");
        int end = footer.limit() - 22;
        int directorySize = footer.getInt(end + 12), directoryStart = footer.getInt(end + 16);
        int entryCount = footer.getShort(end + 10) & 0xffff;
        if (footer.getInt(end) != 0x06054b50 || footer.getInt(end + 4) != 0 || footer.getShort(end + 20) != 0
                || entryCount != (footer.getShort(end + 8) & 0xffff)
                || directoryStart <= 0 || directoryStart >= end || directorySize != end - directoryStart) {
            throw new IOException("Invalid room ZIP directory");
        }
        return directoryStart;
    }
}
