package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIcon;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.watabou.noosa.ui.Component;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Image;
import dev.spdmaker.mp.protocol.Wire;
import static dev.spdmaker.mp.client.HudText.text;

final class WndPartyMember extends Window {
    private final NativeRoom room;
    private final int id;
    private final StyledButton gift;

    WndPartyMember(NativeRoom room, Wire.Member member) {
        this.room = room;
        id = member.id;
        int width = Math.min(142, PixelScene.uiCamera.width - 20);
        HeroClass type = NativePartyOverlay.heroClass(member);
        Image avatar = HeroSprite.avatar(type, member.armorTier);
        avatar.x = 2; avatar.y = 2;
        add(avatar);
        RenderedTextBlock name = PixelScene.renderTextBlock(9);
        name.setHightlighting(false);
        NativePartyOverlay.fit(name, RoomScene.display(member.name, 32), width - 26);
        name.hardlight(NativePartyOverlay.color(member));
        name.setPos(24, 0);
        add(name);
        String location = member.branch == 0 ? text("location", member.depth) : text("branch_location", member.depth, member.branch);
        RenderedTextBlock detail = PixelScene.renderTextBlock(6);
        detail.setHightlighting(false);
        detail.text(text("level", Messages.titleCase(type.title()), member.level) + "\n"
                + text("hp", member.hp, member.maxHp) + "\n" + location + "\n" + NativePartyOverlay.decision(member), width - 24);
        detail.setPos(24, name.bottom() + 2);
        add(detail);
        float y = Math.max(avatar.height() + 3, detail.bottom() + 4);
        int columns = width / 18, i = 0;
        Component effects = new Component();
        for (Wire.Effect effect : member.effects) {
            StyledButton buff = new StyledButton(Chrome.Type.TOAST_TR, "", 6) {
                @Override protected String hoverText() { return effect.name; }
                @Override protected void onClick() {
                    GameScene.show(new WndTitledMessage(
                            new BuffIcon(effect.icon, true), RoomScene.display(effect.name, 32), ""));
                }
            };
            buff.icon(new BuffIcon(effect.icon, true));
            buff.setRect((i % columns) * 18, (i / columns) * 18, 18, 18);
            effects.add(buff);
            i++;
        }
        if (i > 0) {
            int total = (i + columns - 1) / columns * 18;
            effects.setSize(width, total);
            ScrollPane scroll = new ScrollPane(effects);
            add(scroll);
            int viewport = Math.min(total, Math.max(18, (int) (PixelScene.uiCamera.height - y - 39)));
            scroll.setRect(0, y, width, viewport);
            y += viewport;
        }
        gift = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("gift"), 7) {
            @Override protected void onClick() { if (room.canGift(id)) { hide(); room.gift(id); } }
            @Override protected String hoverText() { return HudText.text(room.canGift(id) ? "gift" : "gift_hint"); }
        };
        gift.icon(Icons.BACKPACK_LRG.get());
        gift.setRect(0, y + 3, width, 18);
        gift.enable(room.canGift(id));
        add(gift);
        resize(width, (int) y + 21);
    }

    @Override public void update() { gift.enable(room.canGift(id)); super.update(); }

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
