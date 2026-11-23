package dev.spdmaker.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Dispatches subscriptions captured at registry freeze. Higher priority runs first. */
public final class EventBus {
    static final EventBus EMPTY = new EventBus(new ArrayList<>());
    private final Map<Class<?>, Subscription<?>[]> listeners = new HashMap<>();

    EventBus(List<Subscription<?>> subscriptions) {
        Map<Class<?>, List<Subscription<?>>> byType = new HashMap<>();
        for (Subscription<?> sub : subscriptions) {
            List<Subscription<?>> list = byType.get(sub.type);
            if (list == null) {
                list = new ArrayList<>();
                byType.put(sub.type, list);
            }
            list.add(sub);
        }
        for (Map.Entry<Class<?>, List<Subscription<?>>> entry : byType.entrySet()) {
            List<Subscription<?>> list = entry.getValue();
            // List.sort is API 24. Collections.sort also retains registration order on ties.
            java.util.Collections.sort(list, (a, b) -> Integer.compare(b.priority, a.priority));
            listeners.put(entry.getKey(), list.toArray(new Subscription<?>[list.size()]));
        }
    }

    public boolean hasListeners(Class<? extends Events.Event> eventType) {
        return listeners.containsKey(eventType);
    }

    /** A cancellation stops propagation; otherwise all listeners see the latest event value. */
    public void post(Events.Event event) {
        Subscription<?>[] entries = listeners.get(event.getClass());
        if (entries == null) return;
        Events.Cancellable cancellable = event instanceof Events.Cancellable ? (Events.Cancellable) event : null;
        for (Subscription<?> entry : entries) {
            if (cancellable != null && cancellable.cancelled()) break;
            entry.notify(event);
        }
    }

    @FunctionalInterface
    public interface Listener<E extends Events.Event> {
        void onEvent(E event);
    }

    static final class Subscription<E extends Events.Event> {
        final Class<E> type;
        final int priority;
        final Listener<? super E> listener;

        Subscription(Class<E> type, int priority, Listener<? super E> listener) {
            this.type = Objects.requireNonNull(type);
            this.priority = priority;
            this.listener = Objects.requireNonNull(listener);
        }

        void notify(Events.Event event) {
            listener.onEvent(type.cast(event));
        }
    }
}
