package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.HolyLance;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.GnollGeomancer;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.SpiritBow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.Crossbow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.*;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.darts.Dart;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ScorpioSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.TenguSprite;

/** Native missile presentation profiles. The wire never supplies a Java class name. */
public final class RoomProjectile {
    private static final int GENERIC = 0, DART = 1, KNIFE = 2, SPIKE = 3, FISHING = 4, SPEAR = 5,
            KUNAI = 6, JAVELIN = 7, TRIDENT = 8, ARROW = 9, LANCE = 11,
            BOULDER = 12, BOOMERANG = 13, BOLAS = 14, SHURIKEN = 15, TENGU = 16;
    static final int SCORPIO = 10;
    private static final int CROSSBOW = 0x20;

    private RoomProjectile() { }

    static int profile(Item item, Char source) {
        if (item instanceof Dart) return crossbow(source) ? DART | CROSSBOW : DART;
        if (item instanceof ThrowingKnife) return KNIFE;
        if (item instanceof ThrowingSpike) return SPIKE;
        if (item instanceof FishingSpear) return FISHING;
        if (item instanceof ThrowingSpear) return SPEAR;
        if (item instanceof Kunai) return KUNAI;
        if (item instanceof Javelin) return JAVELIN;
        if (item instanceof Trident) return TRIDENT;
        if (item instanceof SpiritBow.SpiritArrow) return ARROW;
        if (item instanceof ScorpioSprite.ScorpioShot) return SCORPIO;
        if (item instanceof HolyLance.HolyLanceVFX) return LANCE;
        if (item instanceof GnollGeomancer.Boulder) return BOULDER;
        if (item instanceof HeavyBoomerang) return BOOMERANG;
        if (item instanceof Bolas) return BOLAS;
        if (item instanceof TenguSprite.TenguShuriken) return TENGU;
        if (item instanceof Shuriken) return SHURIKEN;
        return GENERIC;
    }

    static boolean valid(int profile, float color, float period, boolean registered) {
        return (registered ? profile == GENERIC : profile == (DART | CROSSBOW) || profile >= GENERIC && profile <= TENGU)
                && color >= 0 && color <= 0xFFFFFF && color == (int) color
                && period >= 0 && period <= 10 && (period != 0 || color == 0);
    }

    public static Item art(RoomEffects.Event event) {
        if (!event.itemId().isEmpty()) return new RoomItemArt(event);
        Item item;
        switch (event.icon & ~CROSSBOW) {
            case DART: item = new Dart(); break;
            case KNIFE: item = new ThrowingKnife(); break;
            case SPIKE: item = new ThrowingSpike(); break;
            case FISHING: item = new FishingSpear(); break;
            case SPEAR: item = new ThrowingSpear(); break;
            case KUNAI: item = new Kunai(); break;
            case JAVELIN: item = new Javelin(); break;
            case TRIDENT: item = new Trident(); break;
            case ARROW: item = new SpiritBow().knockArrow(); break;
            case SCORPIO: item = new ScorpioSprite().new ScorpioShot(); break;
            case LANCE: item = new HolyLance.HolyLanceVFX(); break;
            case BOULDER: item = new GnollGeomancer.Boulder(); break;
            case BOOMERANG: item = new HeavyBoomerang(); break;
            case BOLAS: item = new Bolas(); break;
            case SHURIKEN: item = new Shuriken(); break;
            case TENGU: item = new TenguSprite.TenguShuriken(); break;
            default: item = new AtlasProjectile(); break;
        }
        item.image = event.value;
        return item;
    }

    /** Correct the vanilla dart setup, which consults the viewing hero rather than the launcher. */
    public static float durationScale(RoomEffects.Event event, Item art, Hero viewer) {
        if (!(art instanceof Dart)) return 1;
        float viewerScale = crossbow(viewer) ? 3f : 1f;
        float launcherScale = event.kind == RoomEffects.Kind.PROJECTILE && (event.icon & CROSSBOW) != 0 ? 3f : 1f;
        return viewerScale / launcherScale;
    }

    private static boolean crossbow(Char actor) {
        return actor instanceof Hero && (((Hero) actor).belongings.weapon() instanceof Crossbow
                || ((Hero) actor).belongings.secondWep() instanceof Crossbow);
    }

    private static final class AtlasProjectile extends Item { }
}
