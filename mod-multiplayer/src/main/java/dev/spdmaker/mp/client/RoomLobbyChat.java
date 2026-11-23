package dev.spdmaker.mp.client;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Game;
import com.watabou.noosa.ui.Component;
import dev.spdmaker.mp.RoomRules;
import dev.spdmaker.mp.protocol.Wire;

import java.util.List;
import java.util.function.Consumer;

import static dev.spdmaker.mp.client.RoomUi.*;

/** Live, bounded history of the room's existing server-broadcast chat messages. */
final class RoomLobbyChat extends Modal {
    private final RoomClient client;
    private final Component history = new Component();
    private final ScrollPane scroll = new ScrollPane(history);
    private final Action send;
    private final int viewWidth, viewHeight;
    private List<Wire.Message> shown;
    private float refreshIn;

    RoomLobbyChat(RoomClient client, Consumer<Window> show) {
        this.client = client;
        viewWidth = modalWidth();
        viewHeight = Math.max(32, Math.min(94, modalHeight() - 38));
        line(this, t("chat_title"), 9, GOLD, 0, 1, viewWidth);
        card(this, Chrome.Type.TOAST_TR_HEAVY, 0, 15, viewWidth, viewHeight);
        add(scroll);
        int y = 18 + viewHeight, half = (viewWidth - 2) / 2;
        send = button(this, t("write_message"), null, null, () -> {
            show.accept(new Input(t("write_message"), null, "", 512, t("send"), text -> {
                if (!client.joined()) return;
                if (RoomRules.chat(text)) client.chat(text);
                else show.accept(new Options(t("chat_title"), t("invalid_message"), index -> { }, t("close")));
            }));
        }, 0, y, half, BUTTON);
        send.accent(true);
        button(this, t("close"), null, null, this::hide, half + 2, y, viewWidth - half - 2, BUTTON);
        resize(viewWidth, y + BUTTON);
        reload();
    }

    static String messageLine(Wire.Message message) {
        return t("chat_line", message.playerId == 0 ? t("room") : message.name,
                message.playerId == 0 ? RoomScene.localizedStatus(message.text) : message.text);
    }

    private void reload() {
        List<Wire.Message> messages = client.messages();
        if (messages.equals(shown)) return;
        shown = messages;
        float oldY = history.camera.scroll.y;
        boolean follow = oldY >= history.height() - scroll.height() - 2;
        history.clear();
        float y = 2;
        if (messages.isEmpty()) {
            line(history, t("no_messages"), 6, MUTED, 2, y, viewWidth - 12);
        } else {
            for (Wire.Message message : messages) {
                RenderedTextBlock entry = label(history, 6, message.playerId == 0 ? WARM : INK, 2, y);
                wrapped(entry, messageLine(message), viewWidth - 14);
                y = entry.bottom() + 3;
            }
        }
        history.setSize(viewWidth - 8, Math.max(viewHeight - 4, (float) Math.ceil(y + 2)));
        scroll.setRect(4, 17, viewWidth - 8, viewHeight - 4);
        scroll.scrollTo(0, follow ? history.height() : oldY);
    }

    @Override public synchronized void update() {
        super.update();
        send.enabled(client.joined());
        refreshIn -= Game.elapsed;
        if (refreshIn <= 0) {
            reload();
            refreshIn = 0.25f;
        }
    }
}
