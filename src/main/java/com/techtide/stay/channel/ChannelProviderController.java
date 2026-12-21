package com.techtide.stay.channel;

import com.techtide.stay.hotel.MemberRole;
import com.techtide.stay.security.HotelAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells the dashboard what each connectivity provider can and cannot do, so it never over-promises. */
@RestController
@RequestMapping("/api/admin/hotels/{hotelId}/channel-providers")
@HotelAccess(MemberRole.MANAGER)
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: channel providers")
public class ChannelProviderController {
    /**
     * @param provider     provider id
     * @param capabilities what it implements
     * @param note         limitation note for staff
     */
    public record ProviderView(ConnectivityProvider provider, ProviderCapabilities capabilities, String note) {}

    private final ChannelProviderRegistry registry;

    /**
     * @param registry provider registry
     */
    public ChannelProviderController(ChannelProviderRegistry registry) {
        this.registry = registry;
    }

    /**
     * @param hotelId hotel id (checked by the access interceptor)
     * @return every provider with its capabilities
     */
    @GetMapping
    @Operation(summary = "List connectivity providers and what each supports")
    public List<ProviderView> list(@PathVariable UUID hotelId) {
        return registry.all().stream().map(p -> new ProviderView(p.id(), p.capabilities(), p.statusNote())).toList();
    }
}
