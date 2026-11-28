package dev.spdmaker.mp.client;

import com.badlogic.gdx.Input;
import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import static dev.spdmaker.mp.client.HudText.text;

final class WndRoomQuickMenu extends Window {
    private final NativeRoom room;
    private final StyledButton ping, wait, lock, copy, save;

    WndRoomQuickMenu(NativeRoom room) {
        this.room = room;
        int width = Math.min(152, PixelScene.uiCamera.width - 20);
        int col = (width - 2) / 2;
        row(text("party_details"), Icons.INFO, 0, 0, col, room::openParty);
        row(text("chat"), Icons.SCROLL_GREY, col + 2, 0, width - col - 2, room::chat);
        ping = row(NativeRoomHud.markShortcutAvailable() ? text("mark_key", Input.Keys.toString(NativeRoomHud.MARK_KEY))
                : text("mark"), Icons.TARGET, 0, 1, col, room::selectMark);
        wait = row(text("wait"), Icons.BUSY, col + 2, 1, width - col - 2, () -> room.waitMe(false));
        copy = row(text("copy"), Icons.COPY, 0, 2, col, room::copyInvite);
        lock = row(text("wait_long"), Icons.BUSY, col + 2, 2, width - col - 2, () -> room.waitMe(true));
        row(text("latency"), Icons.INFO, 0, 3, col, room::ping);
        row(text("leave"), Icons.EXIT, col + 2, 3, width - col - 2, room::leave);
        if (room.canSave()) {
            save = row(text("save_game"), Icons.DATA, 0, 4, width, room::openSaveMenu);
            save.textColor(TITLE_COLOR);
            resize(width, 108);
        } else {
            save = null;
            resize(width, 86);
        }
        updateActions();
    }

    private StyledButton row(String label, Icons icon, int x, int row, int width, Runnable run) {
        StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON, label, 6) {
            @Override protected void onClick() { hide(); run.run(); }
            @Override protected String hoverText() { return label; }
        };
        button.icon(icon.get());
        button.multiline = true;
        button.setRect(x, row * 22, width, 20);
        add(button);
        return button;
    }

    @Override public void update() { updateActions(); super.update(); }

    private void updateActions() {
        ping.enable(room.canMark());
        wait.enable(room.canWait());
        lock.enable(room.canWait());
        copy.enable(room.canCopyInvite());
        if (save != null) save.enable(room.canSave());
    }
}
