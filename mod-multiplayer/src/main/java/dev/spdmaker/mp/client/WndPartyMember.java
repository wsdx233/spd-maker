package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.ItemSlot;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTabbed;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.gltextures.SmartTexture;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.bridge.NativePlay;
import dev.spdmaker.mp.protocol.Wire;

import java.util.List;

import static dev.spdmaker.mp.client.HudText.text;

/** Tabbed teammate inspection window: Hero Stats/Buffs + Equipment/Backpack preview. */
final class WndPartyMember extends WndTabbed {
    private final NativeRoom room;
    private final int id;
    private final int winWidth, winHeight;
    private final Group statsTab = new Group();
    private final Group bagTab = new Group();
    private StyledButton giftBtn, followBtn;
    private long shownProfileSeq = -1;
    private Wire.Member shownMember;

    WndPartyMember(NativeRoom room, Wire.Member member) {
        super();
        this.room = room;
        this.id = member.id;
        this.shownMember = member;

        winWidth = Math.min(148, PixelScene.uiCamera.width - 20);
        winHeight = Math.min(168, PixelScene.uiCamera.height - 46);
        resize(winWidth, winHeight);

        add(statsTab);
        add(bagTab);
        bagTab.visible = bagTab.active = false;

        add(new IconTab(Icons.RANKINGS.get()) {
            @Override protected void select(boolean value) {
                super.select(value);
                statsTab.visible = statsTab.active = selected;
            }
        });
        add(new IconTab(Icons.BACKPACK_LRG.get()) {
            @Override protected void select(boolean value) {
                super.select(value);
                bagTab.visible = bagTab.active = selected;
            }
        });
        layoutTabs();
        select(0);

        room.inspectMember(id);
        rebuild(member, matchingProfile());
    }

    private Wire.MemberProfile matchingProfile() {
        Wire.MemberProfile profile = room.inspectedProfile();
        return profile != null && profile.seatId == id ? profile : null;
    }

    @Override public void update() {
        super.update();
        Wire.Member latest = room.memberById(id);
        long seq = room.inspectedProfileSequence();
        Wire.MemberProfile profile = matchingProfile();
        if (seq != shownProfileSeq && profile != null) {
            shownProfileSeq = seq;
            rebuild(latest != null ? latest : shownMember, profile);
        } else if (latest != null && latest != shownMember) {
            shownMember = latest;
            if (giftBtn != null) giftBtn.enable(room.canGift(id));
            if (followBtn != null) followBtn.enable(room.canFollowMember(id));
        }
    }

    private void rebuild(Wire.Member member, Wire.MemberProfile profile) {
        statsTab.clear();
        bagTab.clear();
        buildStatsTab(member, profile);
        buildBagTab(profile);
    }

    private void buildStatsTab(Wire.Member member, Wire.MemberProfile profile) {
        HeroClass type = NativePartyOverlay.heroClass(member);
        int armorTier = profile != null ? profile.armorTier : member.armorTier;
        int lvl = profile != null ? profile.level : member.level;
        int hp = profile != null ? profile.hp : member.hp;
        int maxHp = profile != null ? profile.maxHp : member.maxHp;
        int shield = profile != null ? profile.shield : member.shield;
        int exp = profile != null ? profile.exp : member.exp;
        int maxExp = profile != null ? profile.maxExp : member.maxExp;
        int str = profile != null ? profile.str : member.str;
        int baseStr = profile != null ? profile.baseStr : str;
        int subClassOrd = profile != null ? profile.subClass : member.subClass;
        int depth = profile != null ? profile.depth : member.depth;
        int branch = profile != null ? profile.branch : member.branch;
        int color = NativePartyOverlay.color(member);

        Image avatar = HeroSprite.avatar(type, armorTier);
        avatar.x = 2;
        avatar.y = 2;
        statsTab.add(avatar);

        RenderedTextBlock name = PixelScene.renderTextBlock(9);
        name.setHightlighting(false);
        NativePartyOverlay.fit(name, RoomScene.display(member.name, 26), winWidth - 26);
        name.hardlight(color);
        name.setPos(24, 0);
        statsTab.add(name);

        String classLine = Messages.titleCase(type.title());
        HeroSubClass[] subs = HeroSubClass.values();
        if (subClassOrd > 0 && subClassOrd < subs.length && subs[subClassOrd] != HeroSubClass.NONE) {
            classLine += " (" + Messages.titleCase(subs[subClassOrd].title()) + ")";
        }
        RenderedTextBlock sub = PixelScene.renderTextBlock(6);
        sub.setHightlighting(false);
        sub.text(text("level", classLine, lvl), winWidth - 26);
        sub.hardlight(0xDCDCDC);
        sub.setPos(24, name.bottom() + 2);
        statsTab.add(sub);

        float y = Math.max(avatar.y + avatar.height() + 4, sub.bottom() + 4);

        // HP + Shield bar
        float hpRatio = maxHp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) hp / maxHp));
        float shRatio = maxHp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) (hp + shield) / maxHp));
        addBar(statsTab, 0, y, winWidth, 5, 0xFF392328,
                hpRatio <= .25f ? 0xFFE05246 : hpRatio <= .5f ? 0xFFE0A446 : 0xFF66CC66,
                hpRatio, shield > 0 ? 0xFF72D5FF : 0, shRatio);
        y += 6;

        // EXP bar
        float expRatio = maxExp <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) exp / maxExp));
        addBar(statsTab, 0, y, winWidth, 2.5f, 0xFF2B2418, 0xFFECC64B, expRatio, 0, 0f);
        y += 5;

        // Compact 2-column stats grid
        String hpText = shield > 0 ? text("hp_shield", hp, shield, maxHp) : text("hp", hp, maxHp);
        String expText = text("exp", exp, maxExp);
        String strText = str != baseStr ? text("str_bonus", baseStr, str - baseStr) : text("str", str);
        String locText = branch == 0 ? text("location", depth) : text("branch_location", depth, branch);
        String dist = NativePartyOverlay.distanceText(member, room.selfMember(), Dungeon.level != null ? Dungeon.level.width() : 0);
        if (!dist.isEmpty() && member.depth == Dungeon.depth && member.branch == Dungeon.branch) {
            locText += " · " + dist;
        }
        String goldText = profile != null ? text("gold", profile.gold) : "";
        String statusLine = NativePartyOverlay.statusLine(member, room.client());

        StringBuilder meta = new StringBuilder();
        meta.append(hpText).append("   ").append(expText).append('\n');
        meta.append(strText);
        if (!goldText.isEmpty()) meta.append("   ").append(goldText);
        meta.append('\n').append(locText).append(" · ").append(statusLine);

        RenderedTextBlock statsText = PixelScene.renderTextBlock(6);
        statsText.setHightlighting(false);
        statsText.text(meta.toString(), winWidth);
        statsText.setPos(0, y);
        statsTab.add(statsText);
        y = statsText.bottom() + 4;

        // Action buttons pinned to bottom
        boolean showFollow = member.id != room.client().playerId()
                && member.depth == Dungeon.depth && member.branch == Dungeon.branch && member.hp > 0;
        float btnHeight = 18;
        float btnY = winHeight - btnHeight;
        if (showFollow) {
            int half = (winWidth - 2) / 2;
            giftBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("gift"), 6) {
                @Override protected void onClick() { if (room.canGift(id)) { hide(); room.gift(id); } }
                @Override protected String hoverText() { return HudText.text(room.canGift(id) ? "gift" : "gift_hint"); }
            };
            giftBtn.icon(Icons.BACKPACK_LRG.get());
            giftBtn.setRect(0, btnY, half, btnHeight);
            giftBtn.enable(room.canGift(id));
            statsTab.add(giftBtn);

            followBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("follow_btn"), 6) {
                @Override protected void onClick() { if (room.canFollowMember(id)) { hide(); room.followMember(id); } }
            };
            followBtn.icon(Icons.COMPASS.get());
            followBtn.setRect(half + 2, btnY, winWidth - half - 2, btnHeight);
            followBtn.enable(room.canFollowMember(id));
            statsTab.add(followBtn);
        } else {
            giftBtn = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("gift"), 7) {
                @Override protected void onClick() { if (room.canGift(id)) { hide(); room.gift(id); } }
                @Override protected String hoverText() { return HudText.text(room.canGift(id) ? "gift" : "gift_hint"); }
            };
            giftBtn.icon(Icons.BACKPACK_LRG.get());
            giftBtn.setRect(0, btnY, winWidth, btnHeight);
            giftBtn.enable(room.canGift(id));
            statsTab.add(giftBtn);
            followBtn = null;
        }

        // Scrollable buff section between statsText and bottom buttons
        float buffAreaH = btnY - y - 3;
        if (buffAreaH >= 16) {
            Component effects = new Component();
            int columns = Math.max(1, winWidth / 18);
            int idx = 0;
            if (profile != null) {
                for (Wire.ProfileEffect effect : profile.effects) {
                    StyledButton buff = new StyledButton(Chrome.Type.TOAST_TR, "", 6) {
                        @Override protected String hoverText() { return effect.name; }
                        @Override protected void onClick() {
                            GameScene.show(new WndTitledMessage(
                                    new BuffIcon(effect.icon, true),
                                    RoomScene.display(effect.name, 32), effect.desc));
                        }
                    };
                    buff.icon(new BuffIcon(effect.icon, true));
                    buff.setRect((idx % columns) * 18, (idx / columns) * 18, 18, 18);
                    effects.add(buff);
                    idx++;
                }
            } else {
                for (Wire.Effect effect : member.effects) {
                    StyledButton buff = new StyledButton(Chrome.Type.TOAST_TR, "", 6) {
                        @Override protected String hoverText() { return effect.name; }
                        @Override protected void onClick() {
                            GameScene.show(new WndTitledMessage(
                                    new BuffIcon(effect.icon, true),
                                    RoomScene.display(effect.name, 32), ""));
                        }
                    };
                    buff.icon(new BuffIcon(effect.icon, true));
                    buff.setRect((idx % columns) * 18, (idx / columns) * 18, 18, 18);
                    effects.add(buff);
                    idx++;
                }
            }
            if (idx > 0) {
                int total = (idx + columns - 1) / columns * 18;
                effects.setSize(winWidth, total);
                ScrollPane scroll = new ScrollPane(effects);
                statsTab.add(scroll);
                scroll.setRect(0, y, winWidth, Math.min(total, (int) buffAreaH));
            }
        }
    }

    private void buildBagTab(Wire.MemberProfile profile) {
        if (profile == null) {
            RenderedTextBlock loading = PixelScene.renderTextBlock(text("profile_loading"), 7);
            loading.hardlight(0xCCCCCC);
            loading.setPos((winWidth - loading.width()) / 2f, (winHeight - loading.height()) / 2f);
            bagTab.add(loading);
            return;
        }

        float y = 0;
        RenderedTextBlock eqHeader = PixelScene.renderTextBlock(text("equip_header"), 6);
        eqHeader.hardlight(TITLE_COLOR);
        eqHeader.setPos(0, y);
        bagTab.add(eqHeader);
        y = eqHeader.bottom() + 2;

        // 5 or 6 equipped slots across the top
        Wire.ProfileItem[] equipped = new Wire.ProfileItem[6];
        for (Wire.ProfileItem item : profile.equipment) {
            if (item.slot >= 0 && item.slot < equipped.length) equipped[item.slot] = item;
        }
        int eqSlots = equipped[5] != null ? 6 : 5;
        int gap = 2;
        int slotW = Math.min(26, (winWidth - gap * (eqSlots - 1)) / eqSlots);
        int slotH = 24;
        int[] placeholders = {
                ItemSpriteSheet.WEAPON_HOLDER, ItemSpriteSheet.ARMOR_HOLDER,
                ItemSpriteSheet.ARTIFACT_HOLDER, ItemSpriteSheet.SOMETHING,
                ItemSpriteSheet.RING_HOLDER, ItemSpriteSheet.WEAPON_HOLDER
        };
        float startX = (winWidth - (eqSlots * slotW + (eqSlots - 1) * gap)) / 2f;
        for (int i = 0; i < eqSlots; i++) {
            PreviewSlot slot = new PreviewSlot(equipped[i], placeholders[i]);
            slot.setRect(startX + i * (slotW + gap), y, slotW, slotH);
            bagTab.add(slot);
        }
        y += slotH + 4;

        RenderedTextBlock bagHeader = PixelScene.renderTextBlock(text("bag_header", profile.backpack.size()), 6);
        bagHeader.hardlight(TITLE_COLOR);
        bagHeader.setPos(0, y);
        bagTab.add(bagHeader);
        y = bagHeader.bottom() + 2;

        float remainingH = winHeight - y;
        if (profile.backpack.isEmpty()) {
            RenderedTextBlock empty = PixelScene.renderTextBlock(text("bag_empty"), 6);
            empty.hardlight(0x999999);
            empty.setPos(0, y + 6);
            bagTab.add(empty);
            return;
        }

        int cols = 5;
        int bSlotW = (winWidth - gap * (cols - 1)) / cols;
        int bSlotH = 24;
        Component grid = new Component();
        List<Wire.ProfileItem> items = profile.backpack;
        for (int i = 0; i < items.size(); i++) {
            PreviewSlot slot = new PreviewSlot(items.get(i), ItemSpriteSheet.SOMETHING);
            slot.setRect((i % cols) * (bSlotW + gap), (i / cols) * (bSlotH + gap), bSlotW, bSlotH);
            grid.add(slot);
        }
        int rows = (items.size() + cols - 1) / cols;
        int gridH = rows * bSlotH + Math.max(0, rows - 1) * gap;
        grid.setSize(winWidth, gridH);
        ScrollPane scroll = new ScrollPane(grid);
        bagTab.add(scroll);
        scroll.setRect(0, y, winWidth, Math.max(24, remainingH));
    }

    private static void addBar(Group parent, float x, float y, float w, float h,
                               int bgColor, int fillColor, float ratio, int overColor, float overRatio) {
        ColorBlock bg = new ColorBlock(w, h, bgColor);
        bg.x = x;
        bg.y = y;
        parent.add(bg);
        if (overColor != 0 && overRatio > ratio) {
            ColorBlock over = new ColorBlock(Math.max(1f, w * overRatio), h, overColor);
            over.x = x;
            over.y = y;
            parent.add(over);
        }
        if (ratio > 0f) {
            ColorBlock fill = new ColorBlock(Math.max(1f, w * ratio), h, fillColor);
            fill.x = x;
            fill.y = y;
            parent.add(fill);
        }
    }

    private static ItemSprite itemSprite(Wire.ProfileItem item, int placeholder) {
        ItemSprite sprite;
        if (item == null) {
            sprite = new ItemSprite(placeholder, null);
            sprite.alpha(0.35f);
            return sprite;
        }
        ItemSprite.Glowing glow = item.glowPeriod > 0f ? new ItemSprite.Glowing(item.glowColor, item.glowPeriod) : null;
        if (!item.contentId.isEmpty()) {
            NativePlay.Controller ctrl = NativePlay.controller();
            SmartTexture tex = ctrl == null ? null : ctrl.weaponTexture(item.contentId);
            if (tex != null) {
                sprite = new ItemSprite();
                sprite.texture(tex);
                if (glow != null) sprite.glow(glow);
                return sprite;
            }
        }
        sprite = new ItemSprite(item.image, glow);
        return sprite;
    }

    private static final class PreviewSlot extends Button {
        private final Wire.ProfileItem item;
        private final NinePatch bg = Chrome.get(Chrome.Type.TOAST_TR);
        private final ItemSprite sprite;
        private BitmapText topLeft, bottomRight;

        PreviewSlot(Wire.ProfileItem item, int placeholder) {
            this.item = item;
            bg.alpha(item == null ? 0.45f : 0.9f);
            add(bg);
            sprite = itemSprite(item, placeholder);
            add(sprite);
            if (item != null) {
                if (item.cursed && item.cursedKnown) bg.hardlight(0xCC6666);
                if (item.quantity > 1) {
                    topLeft = new BitmapText(Integer.toString(item.quantity), PixelScene.pixelFont);
                    topLeft.measure();
                    add(topLeft);
                }
                if (item.levelKnown && item.level != 0) {
                    bottomRight = new BitmapText(item.level > 0 ? "+" + item.level : Integer.toString(item.level), PixelScene.pixelFont);
                    bottomRight.hardlight(item.level > 0 ? ItemSlot.UPGRADED : ItemSlot.DEGRADED);
                    bottomRight.measure();
                    add(bottomRight);
                }
            }
        }

        @Override protected void layout() {
            super.layout();
            bg.x = x;
            bg.y = y;
            bg.size(width, height);
            sprite.x = x + (width - sprite.width()) / 2f;
            sprite.y = y + (height - sprite.height()) / 2f;
            PixelScene.align(sprite);
            if (topLeft != null) {
                topLeft.x = x + 2;
                topLeft.y = y + 1;
                PixelScene.align(topLeft);
            }
            if (bottomRight != null) {
                bottomRight.x = x + width - bottomRight.width() - 2;
                bottomRight.y = y + height - bottomRight.height() - 1;
                PixelScene.align(bottomRight);
            }
        }

        @Override protected void onClick() {
            if (item == null) return;
            int color = Window.TITLE_COLOR;
            if (item.levelKnown && item.level > 0) color = ItemSlot.UPGRADED;
            else if (item.levelKnown && item.level < 0) color = ItemSlot.DEGRADED;
            WndTitledMessage wnd = new WndTitledMessage(
                    itemSprite(item, ItemSpriteSheet.SOMETHING),
                    RoomScene.display(item.name, 48),
                    item.info.isEmpty() ? item.name : item.info);
            GameScene.show(wnd);
        }

        @Override protected String hoverText() {
            return item == null ? null : item.name;
        }
    }

    static final class Party extends Window {
        Party(NativeRoom room, Wire.Snapshot view, int self) {
            int width = Math.min(142, PixelScene.uiCamera.width - 20);
            RenderedTextBlock title = PixelScene.renderTextBlock(text("party", view.members.size()), 9);
            title.hardlight(TITLE_COLOR);
            title.setPos(0, 0);
            add(title);
            int y = (int) title.bottom() + 4;
            for (Wire.Member member : view.members) {
                if (member.id == self && view.members.size() > 1) continue;
                StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON_TR, RoomScene.display(member.name, 24), 7) {
                    @Override protected void onClick() { hide(); room.openMember(member.id); }
                };
                button.multiline = true;
                button.icon(HeroSprite.avatar(NativePartyOverlay.heroClass(member), member.armorTier));
                button.textColor(NativePartyOverlay.color(member));
                button.setRect(0, y, width, 22);
                add(button);
                y += 24;
            }
            resize(width, y - 2);
        }
    }
}
