package dev.spdmaker.lua;

import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.Names;
import dev.spdmaker.api.WeaponSpec;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** One room's remote assets. A downloaded pack is never mounted in the game registry or written to disk. */
public final class LuaRoomPacks {
    public static final int MAX_PACKS = 8;
    // Not a valid Mod ID; this channel accepts only presentation PNGs, never bytecode or scripts.
    public static final String WEAPON_TEXTURES = "@weapon-textures";
    private static final String ASSET_PREFIX = "@asset:";
    private static final int MAX_TEXTURE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_TEXTURES = 256;
    static final int MAX_ITEM_TEXTURES = 256;
    private static final long MAX_TEXTURE_PIXELS = 4L * 1024 * 1024;
    public static final int MAX_TRANSFER_BYTES = 16 * 1024 * 1024;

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

    static Archive weaponTextures(Set<String> luaPacks) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int count = 0;
        long pixels = 0;
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            for (WeaponSpec spec : ModRuntime.weapons()) {
                if (luaPacks.contains(spec.id.substring(0, spec.id.indexOf(':')))) continue;
                int remaining = MAX_TEXTURE_BYTES - bytes.size() - 6 - spec.id.length();
                if (++count > MAX_TEXTURES || remaining < 33 || spec.id.length() > 193) {
                    throw new IOException("Room weapon texture budget exceeded");
                }
                try (DataInputStream input = new DataInputStream(ModRuntime.open(spec.texture))) {
                    input.readFully(chunk, 0, 33);
                    pixels = countPixels(pixels, chunk, spec.id);
                    png.reset();
                    png.write(chunk, 0, 33);
                    for (int n; (n = input.read(chunk)) != -1;) {
                        if (n > remaining - png.size()) throw new IOException("Room weapon texture budget exceeded");
                        png.write(chunk, 0, n);
                    }
                    output.writeUTF(spec.id);
                    output.writeInt(png.size());
                    png.writeTo(output);
                }
            }
        }
        return count == 0 ? null : new Archive(WEAPON_TEXTURES, bytes.toByteArray());
    }

    private static Map<String, byte[]> receiveTextures(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_TEXTURE_BYTES) throw new IOException("Invalid room texture pack size");
        Map<String, byte[]> textures = new LinkedHashMap<>();
        long pixels = 0;
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
            while (input.available() != 0) {
                String id = input.readUTF();
                int length = input.readInt();
                if (id.length() > 193 || !Names.isQualifiedId(id) || textures.containsKey(id)
                        || textures.size() >= MAX_TEXTURES || length <= 0 || length > input.available()) {
                    throw new IOException("Invalid room texture declaration");
                }
                byte[] png = new byte[length];
                input.readFully(png);
                pixels = countPixels(pixels, png, id);
                textures.put(id, png);
            }
        }
        return textures;
    }

    private static long countPixels(long total, byte[] png, String id) throws IOException {
        long size = LuaPack.pngSize(png, id);
        total += (size >>> 32) * (int) size;
        if (total > MAX_TEXTURE_PIXELS) throw new IOException("Room weapon textures exceed pixel budget");
        return total;
    }

    /** Internal receive-map key, disjoint from every qualified content ID. */
    public static String assetKey(String qualifiedPath) {
        return ASSET_PREFIX + qualifiedPath;
    }

    /** Extract an asset path from a receive-map key, or null for an item ID. */
    public static String assetPath(String key) {
        return key.startsWith(ASSET_PREFIX) ? key.substring(ASSET_PREFIX.length()) : null;
    }

    /** Validate declarations in a fresh VM; retain only item and generic PNGs. */
    public static Map<String, byte[]> receive(String id, byte[] zip) throws IOException {
        if (WEAPON_TEXTURES.equals(id)) return receiveTextures(zip);
        LuaPack pack = LuaPack.roomArchive(zip);
        LuaPack.Manifest manifest = pack.manifest;
        if (manifest == null || !manifest.id.equals(id) || !manifest.hooks.isEmpty()) {
            throw new IOException("Expected the declared universal Lua pack without hooks");
        }
        ScriptRuntime.Program program = ScriptRuntime.compile(pack);
        if (!program.hookIds().isEmpty()) throw new IOException("Room Lua hooks are not supported");
        pack.validate(program.requiredResources());
        Map<String, byte[]> textures = program.roomItems(pack);
        pack.addRoomAssets(textures);
        return textures;
    }
}
