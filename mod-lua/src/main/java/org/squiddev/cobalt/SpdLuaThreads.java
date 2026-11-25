package org.squiddev.cobalt;

/** Restores Cobalt's active coroutine after a synchronous, reentrant host invocation. */
public final class SpdLuaThreads {
    private SpdLuaThreads() { }

    public static void restore(LuaState state, LuaThread thread) {
        state.currentThread = thread;
    }
}
