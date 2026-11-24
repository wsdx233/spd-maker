package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Levitation;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Roots;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.utils.Bundle;
import dev.spdmaker.api.BuffSpec;
import dev.spdmaker.api.ModRuntime;
import dev.spdmaker.api.world.ActionContext;
import dev.spdmaker.api.world.BuffOptions;

import java.lang.reflect.Modifier;
import java.util.Locale;

/** One native actor per registered buff id and target. */
public final class RegisteredBuff extends FlavourBuff implements ContentBundles.Content {
    private static final String STACKS = "spd_bridge.buff_stacks", POWER = "spd_bridge.buff_power";
    private static final String SHIELD = "spd_bridge.buff_shield", TAIL = "spd_bridge.buff_time_tail";
    private String id;
    private String roomName, roomDescription;
    private MirrorBundles.BuffArt roomArt;
    private boolean restoring, mirror, dispatching;
    private Bundle unbound;
    private final ContentScriptState script = new ContentScriptState();
    private int stacks = 1, shield;
    private Float power;
    private float tail;
    private BuffSpec.Modifiers attachedFlags;
    private boolean previouslyFlying, previouslyRooted;

    BuffSpec spec() { return mirror || id == null ? null : ModRuntime.buff(id); }
    int worldStacks() { return stacks; }
    void worldStacks(int count) {
        BuffSpec s = spec();
        stacks = s == null ? count : Math.min(count, s.maxStacks);
    }

    public static boolean apply(Char actor, String id) {
        return apply(actor, id, BuffOptions.DEFAULT) != null;
    }

    static RegisteredBuff apply(Char actor, String id, BuffOptions options) {
        BuffSpec s = ModRuntime.buff(id);
        if (s == null || !actor.isAlive()) return null;
        if (actor instanceof RegisteredMob && ((RegisteredMob) actor).immuneTo(id)) return null;
        RegisteredBuff buff = null;
        for (RegisteredBuff active : actor.buffs(RegisteredBuff.class)) {
            if (id.equals(active.id)) { buff = active; break; }
        }
        boolean fresh = buff == null;
        if (fresh) {
            buff = new RegisteredBuff();
            buff.id = id;
            buff.type = buffType.valueOf(s.type.name());
        }
        float turns = s.kind == BuffSpec.Kind.TIMED ? (options.duration == null ? s.duration : options.duration)
                : Float.POSITIVE_INFINITY;
        if (actor instanceof RegisteredMob && Float.isFinite(turns)) turns *= ((RegisteredMob) actor).resistanceTo(id);
        turns = GameEvents.buffDuration(buff, actor, turns);
        if (turns < 0) return null;
        // The event can remove the actor or the original buff.
        if (!actor.isAlive() || !fresh && !buff.attached()) return null;
        if (fresh) {
            for (RegisteredBuff active : actor.buffs(RegisteredBuff.class)) if (id.equals(active.id)) return null;
        }
        int count = options.stacks == null ? 1 : options.stacks;
        if (!fresh) {
            switch (s.stackMode) {
                case EXTEND:
                    turns = bounded((double) buff.duration() + turns);
                    if (options.stacks == null) count = buff.stacks;
                    break;
                case MAX:
                    turns = Math.max(buff.duration(), turns);
                    count = Math.max(buff.stacks, count);
                    break;
                case STACK:
                    turns = Math.max(buff.duration(), turns);
                    count = (int) Math.min(Integer.MAX_VALUE, (long) buff.stacks + count);
                    break;
                case REFRESH:
                    if (options.stacks == null) count = buff.stacks;
                    break;
            }
        }
        buff.worldStacks(count);
        if (options.power != null || fresh) buff.power = options.power;
        if (s.kind == BuffSpec.Kind.SHIELD) {
            int grant = Math.round(Math.max(0, buff.power == null ? s.power : buff.power));
            switch (s.stackMode) {
                case EXTEND: case STACK:
                    buff.shield = (int) Math.min(Integer.MAX_VALUE, (long) buff.shield + grant); break;
                case MAX: buff.shield = Math.max(buff.shield, grant); break;
                default: buff.shield = grant;
            }
        }
        if (options.state != null) {
            for (String key : options.state.keys()) buff.script.put(key, options.state.get(key));
        }
        if (fresh && !buff.attachTo(actor)) return null;
        if (!buff.attached()) return null;
        buff.schedule(s.kind == BuffSpec.Kind.TIMED ? turns : Float.POSITIVE_INFINITY);
        if (fresh) buff.effect(s.onAttach);
        return buff.attached() ? buff : null;
    }

    boolean attached() { return target != null && target.buffs().contains(this); }
    private static float bounded(double n) { return (float) Math.min(Float.MAX_VALUE, n); }
    float duration() {
        BuffSpec s = spec();
        return s != null && s.kind != BuffSpec.Kind.TIMED ? Float.POSITIVE_INFINITY
                : Math.max(0, bounded((double) cooldown() + tail));
    }
    boolean duration(float value) {
        BuffSpec s = spec();
        if (!attached() || (s != null && s.kind != BuffSpec.Kind.TIMED)) return false;
        schedule(value);
        return true;
    }
    private void schedule(float duration) {
        BuffSpec s = spec();
        float delay = s != null && s.onTurn != null ? Math.min(1, duration)
                : Float.isInfinite(duration) ? 1 : duration;
        tail = Float.isFinite(duration) ? Math.max(0, duration - delay) : 0;
        fixTime(cooldown() - delay);
    }
    @Override public boolean act() {
        BuffSpec s = spec();
        if (s == null || s.kind == BuffSpec.Kind.TIMED && duration() <= 0) return super.act();
        schedule(duration());
        effect(s.onTurn);
        return true;
    }

    @Override public boolean attachTo(Char target) {
        if (!super.attachTo(target)) return false;
        BuffSpec s = spec();
        if (s != null) {
            attachedFlags = s.modifiers;
            if (attachedFlags.invisible) target.invisible++;
            if (attachedFlags.paralyzed) target.paralysed++;
            if (attachedFlags.flying) {
                previouslyFlying = target.flying && target.buff(Levitation.class) == null;
                for (RegisteredBuff b : target.buffs(RegisteredBuff.class)) {
                    if (b != this && b.flagFlying()) { previouslyFlying = b.previouslyFlying; break; }
                }
                target.flying = true;
            }
            if (attachedFlags.rooted) {
                previouslyRooted = target.rooted && target.buff(Roots.class) == null;
                for (RegisteredBuff b : target.buffs(RegisteredBuff.class)) {
                    if (b != this && b.flagRooted()) { previouslyRooted = b.previouslyRooted; break; }
                }
                target.rooted = true;
            }
        }
        restoring = false;
        return true;
    }
    boolean flagFlying() { return attachedFlags != null && attachedFlags.flying; }
    boolean flagRooted() { return attachedFlags != null && attachedFlags.rooted; }
    @Override public void detach() {
        if (!attached()) return;
        BuffSpec s = spec();
        if (attachedFlags != null) {
            if (attachedFlags.invisible) target.invisible = Math.max(0, target.invisible - 1);
            if (attachedFlags.paralyzed) target.paralysed = Math.max(0, target.paralysed - 1);
            if (flagFlying()) target.flying = previouslyFlying || target.buff(Levitation.class) != null
                    || target.buffs(RegisteredBuff.class).stream().anyMatch(b -> b != this && b.flagFlying());
            if (flagRooted()) target.rooted = previouslyRooted || target.buff(Roots.class) != null
                    || target.buffs(RegisteredBuff.class).stream().anyMatch(b -> b != this && b.flagRooted());
            attachedFlags = null;
        }
        super.detach();
        if (s != null && !restoring && s.onDetach != null) {
            try { s.onDetach.run(context(), GameWorld.buff(this)); }
            catch (RuntimeException e) { Game.reportException(e); }
        }
    }

    int protect(int damage) {
        BuffSpec s = spec();
        return s == null || damage <= 0 ? damage : script.damage("buff", id, Math.max(0, damage - s.meleeProtection));
    }
    int shielding() {
        BuffSpec s = spec();
        return s != null && s.kind == BuffSpec.Kind.SHIELD ? shield : 0;
    }
    int absorb(int damage) {
        int absorbed = Math.min(damage, shielding());
        if (absorbed <= 0) return damage;
        shield -= absorbed;
        if (shield == 0) detach();
        return damage - absorbed;
    }

    private ActionContext context() { return GameWorld.context(id.substring(0, id.indexOf(':')), target, script); }
    private void effect(BuffSpec.Effect effect) {
        if (effect == null || dispatching) return;
        dispatching = true;
        try { effect.run(context(), GameWorld.buff(this)); }
        catch (RuntimeException e) { Game.reportException(e); }
        finally { dispatching = false; }
    }
    int damage(BuffSpec.Damage callback, Char other, int damage) {
        if (callback == null || dispatching) return damage;
        dispatching = true;
        try { return Math.max(0, callback.apply(context(), GameWorld.buff(this), GameWorld.actor(other), damage)); }
        catch (RuntimeException e) { Game.reportException(e); return damage; }
        finally { dispatching = false; }
    }
    boolean preventDeath(Char source) {
        BuffSpec s = spec();
        if (s == null || s.onDeath == null || dispatching) return false;
        dispatching = true;
        try { return s.onDeath.prevent(context(), GameWorld.buff(this), GameWorld.actor(source)); }
        catch (RuntimeException e) { Game.reportException(e); return false; }
        finally { dispatching = false; }
    }

    @Override public String contentId() { return id; }
    @Override public dev.spdmaker.api.ModState state() { return script; }
    @Override public int icon() {
        if (roomArt != null) return roomArt.icon;
        BuffSpec s = spec();
        if (s == null) return BuffIndicator.NONE;
        return indicator(s.icon);
    }
    private static final java.util.Map<String, Integer> ICONS = nativeIcons();
    private static java.util.Map<String, Integer> nativeIcons() {
        java.util.Map<String, Integer> icons = new java.util.HashMap<>();
        for (var field : BuffIndicator.class.getFields()) {
            if (field.getType() != int.class || !Modifier.isStatic(field.getModifiers()) || field.getName().startsWith("SIZE_")) continue;
            try { icons.put(field.getName(), field.getInt(null)); }
            catch (IllegalAccessException e) { throw new ExceptionInInitializerError(e); }
        }
        return java.util.Map.copyOf(icons);
    }
    static boolean validMirrorIcon(int icon, boolean png) {
        return png ? icon == BuffIndicator.ARMOR : ICONS.containsValue(icon);
    }
    private static int indicator(String name) {
        if (name == null || name.endsWith(".png")) return BuffIndicator.ARMOR;
        return ICONS.getOrDefault(name.replaceFirst("(?i)^vanilla:", "").toUpperCase(Locale.ROOT), BuffIndicator.ARMOR);
    }
    @Override public void tintIcon(Image image) {
        BuffSpec local = spec();
        String path = roomArt != null ? roomArt.png : local == null || local.icon == null || !local.icon.endsWith(".png")
                ? null : local.icon.indexOf(':') >= 0 ? local.icon : id.substring(0, id.indexOf(':') + 1) + local.icon;
        Integer tint = roomArt != null ? roomArt.tint : local == null ? null : local.tint;
        if (path != null) {
            try {
                float width = image.width, height = image.height;
                var texture = mirror ? NativePlay.assetTexture(path) : com.watabou.gltextures.TextureCache.get(path);
                if (texture != null) {
                    image.texture(texture);
                    image.frame(0, 0, texture.width, texture.height);
                    image.width = width;
                    image.height = height;
                }
            } catch (RuntimeException e) { Game.reportException(e); }
        }
        if (tint != null) image.hardlight(tint);
    }
    @Override public String iconTextDisplay() {
        if (roomArt != null) return roomArt.text;
        BuffSpec s = spec();
        if (s == null) return "";
        if (s.iconText != null && attached() && !dispatching) {
            dispatching = true;
            try { String text = s.iconText.text(GameWorld.buff(this)); return text == null ? "" : text; }
            catch (RuntimeException e) { Game.reportException(e); }
            finally { dispatching = false; }
        }
        if (s.kind == BuffSpec.Kind.SHIELD) return Integer.toString(shield);
        if (s.kind == BuffSpec.Kind.COUNTER || stacks > 1) return Integer.toString(stacks);
        return s.kind == BuffSpec.Kind.TIMED ? Integer.toString((int) Math.ceil(duration())) : "";
    }
    @Override public String name() {
        if (roomName != null) return roomName;
        return id == null ? "Missing effect" : ModRuntime.text(id + ".name", Messages.lang().code());
    }
    @Override public String desc() {
        if (roomDescription != null) return roomDescription;
        return spec() == null ? "This effect's mod is not installed." : ModRuntime.text(id + ".desc", Messages.lang().code());
    }

    @Override public void storeInBundle(Bundle bundle) {
        super.storeInBundle(bundle);
        ContentBundles.store(bundle, "buff", id, unbound);
        if (!MirrorBundles.capturing()) {
            bundle.put(STACKS, stacks);
            if (power != null) bundle.put(POWER, power);
            bundle.put(SHIELD, shield);
            bundle.put(TAIL, tail);
            script.store(bundle);
        } else if (id != null) {
            ContentBundles.roomPresentation(bundle, name(), desc());
            BuffSpec local = spec();
            MirrorBundles.storeBuffArt(bundle, roomArt != null ? roomArt : new MirrorBundles.BuffArt(icon(),
                    local == null ? null : MirrorBundles.qualifiedPng(id, local.icon),
                    local == null ? null : local.tint, iconTextDisplay()));
        }
    }
    @Override public void restoreFromBundle(Bundle bundle) {
        id = ContentBundles.readId(bundle);
        restoring = true;
        mirror = MirrorBundles.active() != null;
        BuffSpec s = spec();
        if (mirror) {
            roomName = bundle.getString(ContentBundles.ROOM_NAME);
            roomDescription = bundle.getString(ContentBundles.ROOM_DESCRIPTION);
            roomArt = MirrorBundles.buffArt(MirrorBundles.payload(bundle).opt(MirrorBundles.ROOM_BUFF_ART));
        } else {
            roomArt = null;
            roomName = roomDescription = null;
            unbound = s == null ? bundle : null;
            worldStacks(Math.max(1, bundle.getInt(STACKS)));
            power = bundle.contains(POWER) ? bundle.getFloat(POWER) : null;
            shield = Math.max(0, bundle.getInt(SHIELD));
            tail = Math.max(0, bundle.getFloat(TAIL));
            script.restore(bundle);
        }
        type = s != null ? buffType.valueOf(s.type.name()) : icon() != BuffIndicator.NONE ? buffType.POSITIVE : buffType.NEUTRAL;
        super.restoreFromBundle(bundle);
    }
}
