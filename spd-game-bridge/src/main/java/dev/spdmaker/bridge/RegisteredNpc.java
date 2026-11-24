package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ShopkeeperSprite;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.ModState;
import dev.spdmaker.api.NpcSpec;
import dev.spdmaker.api.SpriteSpec;
import dev.spdmaker.api.world.ActionContext;

/** One friendly proxy for all registered NPCs; uninstalled NPCs remain inert and retain their state. */
public final class RegisteredNpc extends NPC implements ContentBundles.Content {
    private String id, roomName, roomDescription;
    private SpriteSpec roomSprite;
    private boolean mirror;
    private Bundle unbound;
    private final ContentScriptState script = new ContentScriptState();

    public RegisteredNpc() {
        spriteClass = ShopkeeperSprite.class;
        properties.add(Property.IMMOVABLE);
    }

    RegisteredNpc(String id) {
        this();
        this.id = id;
    }

    @Override public String contentId() { return id; }
    @Override public ModState state() { return script; }
    private NpcSpec spec() { return mirror || id == null ? null : ModRuntime.npc(id); }

    @Override public CharSprite sprite() {
        if (mirror) return RegisteredSprites.createMirror(roomSprite, super::sprite);
        NpcSpec spec = spec();
        return spec == null || spec.sprite == null ? super.sprite() : RegisteredSprites.create(spec.sprite, id, super::sprite);
    }

    @Override public String name() {
        if (roomName != null) return roomName;
        return id == null ? "Missing NPC" : ModRuntime.text(id + ".name", Messages.lang().code());
    }

    @Override public String description() {
        if (roomDescription != null) return roomDescription;
        return spec() == null ? "This character's mod is not installed." : ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    @Override public boolean isInvulnerable(Class effect) {
        NpcSpec spec = spec();
        return spec == null || spec.invulnerable || super.isInvulnerable(effect);
    }

    @Override public void damage(int damage, Object src) {
        // Do not route invulnerability through Char.damage: that path assumes a graphical sprite.
        NpcSpec spec = spec();
        if (spec != null && !spec.invulnerable) super.damage(damage, src);
    }

    @Override protected boolean act() {
        spend(Actor.TICK);
        return true;
    }

    @Override public boolean interact(Char customer) {
        NpcSpec spec = spec();
        if (!(customer instanceof Hero) || customer != Dungeon.hero || spec == null || spec.onInteract == null
                || Dungeon.level == null || !Dungeon.level.mobs.contains(this) || !canInteract(customer)) return true;
        ConsumableUse.run(() -> {
            ActionContext context = GameWorld.context(id.substring(0, id.indexOf(':')), this, script);
            spec.onInteract.interact(context, context.hero(), context.actor());
        });
        return true;
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "npc", id, unbound);
        if (MirrorBundles.capturing()) {
            if (id != null) {
                ContentBundles.roomPresentation(bundle, name(), description());
                NpcSpec local = spec();
                MirrorBundles.storeSprite(bundle, id, mirror ? roomSprite : local == null ? null : local.sprite);
            }
        } else script.store(bundle);
    }

    @Override public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        mirror = MirrorBundles.active() != null;
        roomName = mirror ? bundle.getString(ContentBundles.ROOM_NAME) : null;
        roomDescription = mirror ? bundle.getString(ContentBundles.ROOM_DESCRIPTION) : null;
        roomSprite = mirror ? MirrorBundles.readSprite(bundle) : null;
        unbound = !mirror && spec() == null ? bundle : null;
        super.restoreFromBundle(bundle);
        alignment = Alignment.NEUTRAL;
        state = PASSIVE;
        if (!mirror) script.restore(bundle);
    }
}
