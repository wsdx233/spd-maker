package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Gizmo;

/** Render-thread ownership of a room's native chooser and its scene-level child window. */
public final class NativeClassPrompt {
    public interface Chooser {
        NativeClassPrompt roomClassPrompt();
        void roomClassPrompt(NativeClassPrompt prompt);
        int roomChoiceTarget(Gizmo button);
    }

    /** Marks the manual choices, in the order the native constructor adds them. */
    public interface ChoiceButton { }

    @FunctionalInterface public interface Answer {
        void respond(int target, boolean random);
    }

    public interface Confirmation {
        void roomConfirmation(NativeClassPrompt prompt, int target, boolean random);
    }

    private final Window chooser;
    private Answer answer;
    private Window child;

    public NativeClassPrompt(Window chooser, Answer answer) {
        this.chooser = chooser;
        this.answer = answer;
        ((Chooser) chooser).roomClassPrompt(this);
    }

    public static void showChild(Gizmo button, Window child) {
        if (button.parent instanceof Chooser) {
            Chooser owner = (Chooser) button.parent;
            NativeClassPrompt prompt = owner.roomClassPrompt();
            if (prompt != null && prompt.answer != null) {
                prompt.closeChild();
                prompt.child = child;
                if (child instanceof Confirmation) {
                    ((Confirmation) child).roomConfirmation(prompt, owner.roomChoiceTarget(button), !(button instanceof ChoiceButton));
                }
            }
        }
        GameScene.show(child);
    }

    public void confirmed(Window confirmation, int target, boolean random) {
        if (answer == null || child != confirmation || chooser.parent == null || target <= 0) return;
        Answer respond = answer;
        close();
        respond.respond(target, random);
    }

    public void dismissed() {
        Answer respond = answer;
        answer = null;
        closeChild();
        if (respond != null) respond.respond(0, false);
    }

    public void close() {
        answer = null;
        closeChild();
        if (chooser.parent != null) chooser.hide();
    }

    private void closeChild() {
        if (child != null && child.parent != null) child.hide();
        child = null;
    }
}
