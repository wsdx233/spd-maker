package dev.spdmaker.bridge.ui;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.messages.Languages;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndMessage;
import com.watabou.noosa.Game;
import dev.spdmaker.bridge.FrameTrace;

/** Controls for the optional native frame diagnostics host. */
public final class FrameTraceWindow extends Window {
    public enum State { READY, RECORDING, SAVING, SAVE_FAILED }

    public interface Host {
        boolean frameTraceEnabled();
        State frameTraceState();
        void startFrameTrace();
        void stopFrameTrace();
        void shareFrameTrace(PlatformHostBridge.Reply<Boolean> reply);
    }

    public static int addPauseControl(WndGame pause, int width, int height) {
        PlatformHostBridge platform = PlatformHostBridge.Host.current();
        if (!(platform instanceof Host) || !((Host) platform).frameTraceEnabled()) return height;
        Host host = (Host) platform;
        StyledButton button = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("Frame Trace", "帧性能追踪")) {
            @Override protected void onClick() {
                pause.hide();
                GameScene.show(new FrameTraceWindow(host));
            }
        };
        pause.add(button);
        button.setRect(0, height + 3, width, 20);
        return height + 23;
    }

    private final Host host;
    private final int dialogWidth = PixelScene.landscape() ? 144 : 120;
    private final RenderedTextBlock body = PixelScene.renderTextBlock(6);
    private final StyledButton capture, share;
    private State shown;
    private boolean sharing;

    private FrameTraceWindow(Host host) {
        this.host = host;
        RenderedTextBlock title = PixelScene.renderTextBlock(text("Frame Trace", "帧性能追踪"), 9);
        title.hardlight(TITLE_COLOR);
        title.setPos(0, 0);
        add(title);
        body.setPos(0, title.bottom() + 3);
        add(body);
        capture = new StyledButton(Chrome.Type.GREY_BUTTON_TR, "") {
            @Override protected void onClick() { toggleCapture(); }
        };
        add(capture);
        share = new StyledButton(Chrome.Type.GREY_BUTTON_TR, text("Share last report", "分享最新报告")) {
            @Override protected void onClick() { shareReport(); }
        };
        add(share);
        refresh();
    }

    @Override public void update() {
        super.update();
        if (host.frameTraceState() != shown) refresh();
    }

    private void refresh() {
        shown = host.frameTraceState();
        String details = shown == State.SAVE_FAILED
                ? text("Could not save the capture. You can try again or share the previous report.",
                        "无法保存本次追踪。你可以重试或分享上一次的报告。")
                : text("Capture stops after " + FrameTrace.MAX_SECONDS + " seconds or when the app is paused.",
                        "追踪将在 " + FrameTrace.MAX_SECONDS + " 秒后或应用暂停时结束。");
        body.text(details, dialogWidth);
        capture.text(shown == State.SAVING ? text("Saving report…", "正在保存报告…")
                : shown == State.RECORDING ? text("Stop capture", "停止追踪") : text("Start capture", "开始追踪"));
        capture.enable(shown != State.SAVING && !sharing);
        share.enable(shown != State.SAVING && shown != State.RECORDING && !sharing);
        capture.setRect(0, body.bottom() + 3, dialogWidth, 20);
        share.setRect(0, capture.bottom() + 2, dialogWidth, 20);
        resize(dialogWidth, (int) Math.ceil(share.bottom()));
    }

    private void toggleCapture() {
        State state = host.frameTraceState();
        if (sharing || state == State.SAVING) return;
        if (state == State.RECORDING) {
            host.stopFrameTrace();
            refresh();
            return;
        }
        try {
            host.startFrameTrace();
            hide();
        } catch (RuntimeException e) {
            error(text("Could not start frame tracing.", "无法开始帧性能追踪。"));
        }
    }

    private void shareReport() {
        State state = host.frameTraceState();
        if (sharing || state == State.SAVING || state == State.RECORDING) return;
        sharing = true;
        refresh();
        host.shareFrameTrace((found, error) -> {
            sharing = false;
            if (parent == null) return;
            refresh();
            if (error != null) error(text("Could not share the report.", "无法分享报告。"));
            else if (Boolean.FALSE.equals(found)) error(text("No saved report to share.", "没有可分享的报告。"));
        });
    }

    private static void error(String message) {
        if (Game.scene() instanceof GameScene && !Game.switchingScene()) GameScene.show(new WndMessage(message));
    }

    private static String text(String english, String chinese) {
        return Messages.lang() == Languages.CHI_SMPL ? chinese : english;
    }
}
