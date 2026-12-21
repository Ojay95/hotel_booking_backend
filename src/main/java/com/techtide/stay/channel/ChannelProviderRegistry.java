package com.techtide.stay.channel;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Looks up providers by id and fails at startup if an enum value has no implementation. */
@Service
public class ChannelProviderRegistry {
    private final Map<ConnectivityProvider, ChannelProvider> byId = new EnumMap<>(ConnectivityProvider.class);

    /**
     * @param providers every provider bean
     */
    public ChannelProviderRegistry(List<ChannelProvider> providers) {
        for (ChannelProvider p : providers) {
            if (byId.put(p.id(), p) != null) {
                throw new IllegalStateException("Two channel providers claim " + p.id());
            }
        }
        for (ConnectivityProvider id : ConnectivityProvider.values()) {
            if (!byId.containsKey(id)) {
                throw new IllegalStateException("No channel provider implements " + id);
            }
        }
    }

    /**
     * @param id provider id
     * @return its implementation
     */
    public ChannelProvider get(ConnectivityProvider id) {
        return byId.get(id);
    }

    /** @return all providers in enum order */
    public List<ChannelProvider> all() {
        return List.copyOf(byId.values());
    }
}
