package com.techtide.stay.hotel;

import com.techtide.stay.hotel.HotelDtos.*;
import com.techtide.stay.security.HotelAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** REST endpoints for managing a hotel, its rooms, prices and availability. */
@RestController
@RequestMapping("/api/admin/hotels/{hotelId}")
@HotelAccess
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: Hotel & Inventory")
public class HotelAdminController {
    private final HotelAdminService service;

    /** @param service hotel administration service */
    public HotelAdminController(HotelAdminService service) {
        this.service = service;
    }

    /**
     * @param hotelId hotel id
     * @return the hotel profile
     */
    @GetMapping
    @Operation(summary = "Get hotel profile")
    public HotelView get(@PathVariable UUID hotelId) {
        return service.get(hotelId);
    }

    /**
     * @param hotelId hotel id
     * @param patch   fields to change
     * @return the updated profile
     */
    @PatchMapping
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Update profile, branding, allowed origins, or rotate the widget key")
    public HotelView patch(@PathVariable UUID hotelId, @Valid @RequestBody HotelPatch patch) {
        return service.patch(hotelId, patch);
    }

    /**
     * @param hotelId hotel id
     * @return masked payment settings and webhook URLs
     */
    @GetMapping("/payment-settings")
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Read payment settings: which keys are saved (never the keys) and the webhook URLs")
    public PaymentSettingsView getPayments(@PathVariable UUID hotelId) {
        return service.getPaymentSettings(hotelId);
    }

    /**
     * @param hotelId hotel id
     * @param req     payment mode and keys
     * @return masked payment settings
     */
    @PutMapping("/payment-settings")
    @HotelAccess(MemberRole.OWNER)
    @Operation(summary = "Save payment mode and encrypted Stripe/Paystack keys (owner only)")
    public PaymentSettingsView payments(@PathVariable UUID hotelId, @Valid @RequestBody PaymentSettingsRequest req) {
        return service.updatePaymentSettings(hotelId, req);
    }

    /**
     * @param hotelId hotel id
     * @return the hotel's room types
     */
    @GetMapping("/room-types")
    @Operation(summary = "List room types")
    public List<RoomTypeView> listRoomTypes(@PathVariable UUID hotelId) {
        return service.listRoomTypes(hotelId);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @return one room type
     */
    @GetMapping("/room-types/{roomTypeId}")
    @Operation(summary = "Get a room type")
    public RoomTypeView getRoomType(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId) {
        return service.getRoomType(hotelId, roomTypeId);
    }

    /**
     * @param hotelId hotel id
     * @param req     room type values
     * @return the created room type
     */
    @PostMapping("/room-types")
    @ResponseStatus(HttpStatus.CREATED)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Create a room type")
    public RoomTypeView createRoomType(@PathVariable UUID hotelId, @Valid @RequestBody RoomTypeRequest req) {
        return service.saveRoomType(hotelId, null, req);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param req        room type values
     * @return the updated room type
     */
    @PutMapping("/room-types/{roomTypeId}")
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Update a room type")
    public RoomTypeView updateRoomType(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId, @Valid @RequestBody RoomTypeRequest req) {
        return service.saveRoomType(hotelId, roomTypeId, req);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     */
    @DeleteMapping("/room-types/{roomTypeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Delete a room type that has no bookings")
    public void deleteRoomType(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId) {
        service.deleteRoomType(hotelId, roomTypeId);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @return the physical rooms of the type
     */
    @GetMapping("/room-types/{roomTypeId}/units")
    @Operation(summary = "List physical rooms, with their iCal export URLs")
    public List<RoomUnitView> listUnits(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId) {
        return service.listUnits(hotelId, roomTypeId);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     * @return one physical room
     */
    @GetMapping("/room-types/{roomTypeId}/units/{unitId}")
    @Operation(summary = "Get a physical room")
    public RoomUnitView getUnit(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId, @PathVariable UUID unitId) {
        return service.getUnit(hotelId, roomTypeId, unitId);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param req        unit values
     * @return the created unit
     */
    @PostMapping("/room-types/{roomTypeId}/units")
    @ResponseStatus(HttpStatus.CREATED)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Create a physical room")
    public RoomUnitView createUnit(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId, @Valid @RequestBody RoomUnitRequest req) {
        return service.saveUnit(hotelId, roomTypeId, null, req);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     * @param req        unit values
     * @return the updated unit
     */
    @PutMapping("/room-types/{roomTypeId}/units/{unitId}")
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Update a physical room")
    public RoomUnitView updateUnit(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId, @PathVariable UUID unitId, @Valid @RequestBody RoomUnitRequest req) {
        return service.saveUnit(hotelId, roomTypeId, unitId, req);
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     */
    @DeleteMapping("/room-types/{roomTypeId}/units/{unitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Delete a physical room")
    public void deleteUnit(@PathVariable UUID hotelId, @PathVariable UUID roomTypeId, @PathVariable UUID unitId) {
        service.deleteUnit(hotelId, roomTypeId, unitId);
    }

    /**
     * @param hotelId hotel id
     * @return the hotel's rate rules
     */
    @GetMapping("/rate-rules")
    @Operation(summary = "List rate rules")
    public List<RateRuleView> listRules(@PathVariable UUID hotelId) {
        return service.listRules(hotelId);
    }

    /**
     * @param hotelId hotel id
     * @param ruleId  rule id
     * @return one rate rule
     */
    @GetMapping("/rate-rules/{ruleId}")
    @Operation(summary = "Get a rate rule")
    public RateRuleView getRule(@PathVariable UUID hotelId, @PathVariable UUID ruleId) {
        return service.getRule(hotelId, ruleId);
    }

    /**
     * @param hotelId hotel id
     * @param req     rule values
     * @return the created rule
     */
    @PostMapping("/rate-rules")
    @ResponseStatus(HttpStatus.CREATED)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Create a seasonal, weekend, minimum-stay or stop-sell rule")
    public RateRuleView createRule(@PathVariable UUID hotelId, @Valid @RequestBody RateRuleRequest req) {
        return service.saveRule(hotelId, null, req);
    }

    /**
     * @param hotelId hotel id
     * @param ruleId  rule id
     * @param req     rule values
     * @return the updated rule
     */
    @PutMapping("/rate-rules/{ruleId}")
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Update a rate rule")
    public RateRuleView updateRule(@PathVariable UUID hotelId, @PathVariable UUID ruleId, @Valid @RequestBody RateRuleRequest req) {
        return service.saveRule(hotelId, ruleId, req);
    }

    /**
     * @param hotelId hotel id
     * @param ruleId  rule id
     */
    @DeleteMapping("/rate-rules/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @HotelAccess(MemberRole.MANAGER)
    @Operation(summary = "Delete a rate rule")
    public void deleteRule(@PathVariable UUID hotelId, @PathVariable UUID ruleId) {
        service.deleteRule(hotelId, ruleId);
    }

    /**
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return availability and price per room type and night
     */
    @GetMapping("/calendar")
    @Operation(summary = "Daily availability, held, booked, blocked and effective rate per room type")
    public List<CalendarRoomType> calendar(@PathVariable UUID hotelId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.calendar(hotelId, from, to);
    }

    /**
     * @param hotelId hotel id
     * @param req     what to block
     * @return the created block
     */
    @PostMapping("/inventory/block")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Take rooms off sale (maintenance or walk-in block)")
    public BlockView block(@PathVariable UUID hotelId, @Valid @RequestBody BlockRequest req) {
        return service.block(hotelId, req);
    }

    /**
     * @param hotelId hotel id
     * @param blockId id returned when the block was created
     */
    @DeleteMapping("/inventory/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a manual block and put the rooms back on sale")
    public void unblock(@PathVariable UUID hotelId, @RequestParam UUID blockId) {
        service.unblock(hotelId, blockId);
    }

    /**
     * @param hotelId hotel id
     * @return active and upcoming manual blocks, each with the id needed to remove it
     */
    @GetMapping("/inventory/blocks")
    @Operation(summary = "List active and upcoming manual blocks")
    public List<BlockView> listBlocks(@PathVariable UUID hotelId) {
        return service.listBlocks(hotelId);
    }
}
