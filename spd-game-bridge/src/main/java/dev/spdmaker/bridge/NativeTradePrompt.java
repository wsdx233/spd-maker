package dev.spdmaker.bridge;

import java.util.function.IntConsumer;

/** Attaches authority responses to the original trade window's buttons. */
public interface NativeTradePrompt {
    void roomTradeAnswer(IntConsumer answer);
    boolean roomTradeChoose(int target);
}
