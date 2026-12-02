package dev.spdmaker.mp.discovery;

/** Each leg owns its sockets and can browse independently of publishing. Callbacks run off the render thread. */
public interface DiscoveryProvider extends AutoCloseable {
    interface DiscoveryListener {
        void found(ServerListing listing);
        default void offline(String hostPubkey, long createdAtEpochSec) { }
    }

    void startDiscovery(DiscoveryListener listener);
    void stopDiscovery();
    void startPublish(PublishSpec spec);
    void updatePublish(PublishSpec spec);
    void stopPublish();
    @Override void close();
}
