package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.watabou.utils.Random;
import dev.spdmaker.api.MobSpec;
import dev.spdmaker.api.ModRuntime;

/** Independent per-entry mob drops, shared by registered and vanilla mobs. */
public final class MobLoot {
    private MobLoot() { }

    static boolean authoritative() {
        return !NativePlay.active() && MirrorBundles.active() == null && Dungeon.level != null && Dungeon.hero != null;
    }

    static boolean canRoll(Mob mob) {
        return Dungeon.hero.lvl <= mob.maxLvl + 2L;
    }

    public static void vanilla(Mob mob) {
        if (mob instanceof RegisteredMob || mob.alignment != Char.Alignment.ENEMY || !authoritative() || !canRoll(mob)) return;
        String id = VanillaIds.id(mob);
        if (id != null) registered(mob, id);
    }

    static void registered(Mob mob, String id) {
        for (MobSpec.Loot entry : ModRuntime.mobLoot(id)) roll(mob, entry.itemId, entry.chance);
    }

    static void roll(Mob mob, String id, float chance) {
        if (chance == 1 || chance > 0 && Random.Float() < chance) drop(mob, id);
    }

    static void drop(Mob mob, String id) {
        Item item = ContentBundles.newItem(id);
        if (item == null) return;
        Heap heap = Dungeon.level.drop(item, mob.pos);
        if (heap != null && heap.sprite != null) heap.sprite.drop();
    }
}
