package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MobSprite;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.MovieClip.Animation;
import com.watabou.noosa.TextureFilm;
import com.watabou.utils.RectF;
import com.watabou.utils.Reflection;
import dev.spdmaker.api.SpriteSpec;

import java.util.function.Supplier;

/** Shared rendering for registered mobs and NPCs. Missing or malformed artwork leaves the supplied fallback. */
public final class RegisteredSprites {
    private RegisteredSprites() { }

    public interface Animations {
        Animation spdBridge$getIdle();
        Animation spdBridge$getRun();
        Animation spdBridge$getAttack();
        Animation spdBridge$getOperate();
        Animation spdBridge$getDie();
    }

    public static CharSprite create(SpriteSpec spec, String qualifiedOwnerId, CharSprite fallback) {
        return spec == null ? fallback : create(spec, qualifiedOwnerId, () -> fallback);
    }

    static CharSprite create(SpriteSpec spec, String qualifiedOwnerId, Supplier<CharSprite> fallback) {
        return create(spec, qualifiedOwnerId, fallback, false);
    }

    static CharSprite createMirror(SpriteSpec spec, Supplier<CharSprite> fallback) {
        return spec == null ? fallback.get() : create(spec, null, fallback, true);
    }

    static boolean isVanillaBase(String id) {
        return id != null && id.length() <= 128 && id.startsWith("vanilla:") && VanillaIds.type(id, Mob.class) != null;
    }

    private static CharSprite create(SpriteSpec spec, String qualifiedOwnerId, Supplier<CharSprite> fallback, boolean mirror) {
        if (spec.texture == null && spec.baseSprite == null) {
            CharSprite source = fallback.get();
            return spec.tint == null ? source : copyArt(source, spec.tint, () -> source);
        }
        if (spec.baseSprite != null) {
            Class<? extends Mob> mobType = VanillaIds.type(spec.baseSprite, Mob.class);
            Mob mob = mobType == null ? null : Reflection.newInstance(mobType);
            CharSprite source = mob == null || mob.spriteClass == null ? null : Reflection.newInstance(mob.spriteClass);
            if (source == null) return fallback.get();
            try { return copyArt(source, spec.tint, fallback); }
            finally { source.destroy(); }
        }
        String path = spec.texture;
        if (path.indexOf(':') < 0) {
            int separator = qualifiedOwnerId == null ? -1 : qualifiedOwnerId.indexOf(':');
            if (separator < 0) return fallback.get();
            path = qualifiedOwnerId.substring(0, separator + 1) + path;
        }
        SmartTexture texture = mirror ? NativePlay.assetTexture(path) : TextureCache.get(path);
        if (texture == null || texture.width < spec.width || texture.height < spec.height
                || texture.width % spec.width != 0 || texture.height % spec.height != 0) return fallback.get();
        long count = (long) (texture.width / spec.width) * (texture.height / spec.height);
        int[] idle = spec.idle(), run = spec.run(), attack = spec.attack(), die = spec.die();
        if (!fits(idle, count) || !fits(run, count) || !fits(attack, count) || !fits(die, count)) return fallback.get();
        return new RegisteredSprite(texture, spec, idle, run, attack, die);
    }

    private static CharSprite copyArt(CharSprite source, Integer tint, Supplier<CharSprite> fallback) {
        if (source == null || source.texture == null || !(source instanceof Animations)
                || ((Animations) source).spdBridge$getIdle() == null) return fallback.get();
        return new RegisteredSprite(source, tint);
    }

    private static boolean fits(int[] frames, long count) {
        for (int index : frames) if (index >= count) return false;
        return true;
    }

    private static Animation createAnimation(TextureFilm film, int fps, boolean loop, int[] sequence) {
        RectF[] frames = new RectF[sequence.length];
        for (int i = 0; i < frames.length; i++) frames[i] = film.get(sequence[i]);
        return new Animation(fps, loop).frames(frames);
    }

    private static final class RegisteredSprite extends MobSprite {
        private final Integer tint;

        RegisteredSprite(SmartTexture texture, SpriteSpec spec, int[] idle, int[] run, int[] attack, int[] die) {
            tint = null;
            texture(texture);
            TextureFilm film = new TextureFilm(texture, spec.width, spec.height);
            this.idle = createAnimation(film, spec.fps, true, idle);
            this.run = createAnimation(film, spec.fps, true, run);
            this.attack = createAnimation(film, spec.fps, false, attack);
            this.die = createAnimation(film, spec.fps, false, die);
            operate = this.attack.clone();
            zap = this.attack.clone();
            play(this.idle);
        }

        RegisteredSprite(CharSprite art, Integer tint) {
            this.tint = tint;
            texture(art.texture);
            Animations source = (Animations) art;
            idle = source.spdBridge$getIdle().clone();
            run = copy(source.spdBridge$getRun(), idle);
            attack = copy(source.spdBridge$getAttack(), idle);
            operate = copy(source.spdBridge$getOperate(), attack);
            zap = attack.clone();
            die = copy(source.spdBridge$getDie(), idle);
            resetColor();
            play(idle);
        }

        private static Animation copy(Animation animation, Animation fallback) {
            return animation == null ? new Animation(8, false).frames(fallback.frames) : animation.clone();
        }

        @Override public void resetColor() {
            super.resetColor();
            if (tint != null) hardlight(tint);
        }
    }
}
