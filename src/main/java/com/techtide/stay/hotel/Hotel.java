package com.techtide.stay.hotel;

import com.techtide.stay.booking.*;
import com.techtide.stay.channel.*;
import com.techtide.stay.hotel.*;
import com.techtide.stay.payment.*;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import jakarta.persistence.Table;
import org.hibernate.annotations.*;
import org.hibernate.type.SqlTypes;

/** A tenant: one hotel property. Maps the {@code hotels} table. */
@Entity
@Table(name = "hotels")
public class Hotel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "name")
    private String name;

    @Column(name = "slug")
    private String slug;

    @Column(name = "currency", length = 3)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency = "GBP";

    @Column(name = "timezone")
    private String timezone = "Europe/London";

    @Column(name = "country_code", length = 2)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String countryCode = "GB";

    @Column(name = "address_line")
    private String addressLine;

    @Column(name = "city")
    private String city;

    @Column(name = "postcode")
    private String postcode;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone")
    private String contactPhone;

    @Column(name = "widget_public_key")
    private String widgetPublicKey;

    @Column(name = "allowed_origins")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> allowedOrigins = new ArrayList<>();

    @Column(name = "brand_config")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String,Object> brandConfig = new HashMap<>();

    @Column(name = "payment_mode")
    @Enumerated(EnumType.STRING)
    private PaymentMode paymentMode = PaymentMode.PAY_ON_ARRIVAL;

    @Column(name = "stripe_publishable_key")
    private String stripePublishableKey;

    @Column(name = "stripe_secret_encrypted")
    private String stripeSecretEncrypted;

    @Column(name = "stripe_webhook_secret_encrypted")
    private String stripeWebhookSecretEncrypted;

    @Column(name = "paystack_public_key")
    private String paystackPublicKey;

    @Column(name = "paystack_secret_encrypted")
    private String paystackSecretEncrypted;

    @Column(name = "deposit_percent")
    private int depositPercent = 100;

    @Column(name = "tax_percent")
    private BigDecimal taxPercent = BigDecimal.ZERO;

    @Column(name = "hold_ttl_minutes")
    private int holdTtlMinutes = 15;

    @Column(name = "ota_commission_baseline_percent")
    private BigDecimal otaCommissionBaselinePercent = new BigDecimal("15.00");

    @Column(name = "check_in_time")
    private String checkInTime = "15:00";

    @Column(name = "check_out_time")
    private String checkOutTime = "11:00";

    @Column(name = "is_active")
    private boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the name */
    public String getName() { return name; }

    /** @param name the name to set */
    public void setName(String name) { this.name = name; }

    /** @return the slug */
    public String getSlug() { return slug; }

    /** @param slug the slug to set */
    public void setSlug(String slug) { this.slug = slug; }

    /** @return the currency */
    public String getCurrency() { return currency; }

    /** @param currency the currency to set */
    public void setCurrency(String currency) { this.currency = currency; }

    /** @return the timezone */
    public String getTimezone() { return timezone; }

    /** @param timezone the timezone to set */
    public void setTimezone(String timezone) { this.timezone = timezone; }

    /** @return the country code */
    public String getCountryCode() { return countryCode; }

    /** @param countryCode the country code to set */
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }

    /** @return the address line */
    public String getAddressLine() { return addressLine; }

    /** @param addressLine the address line to set */
    public void setAddressLine(String addressLine) { this.addressLine = addressLine; }

    /** @return the city */
    public String getCity() { return city; }

    /** @param city the city to set */
    public void setCity(String city) { this.city = city; }

    /** @return the postcode */
    public String getPostcode() { return postcode; }

    /** @param postcode the postcode to set */
    public void setPostcode(String postcode) { this.postcode = postcode; }

    /** @return the contact email */
    public String getContactEmail() { return contactEmail; }

    /** @param contactEmail the contact email to set */
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }

    /** @return the contact phone */
    public String getContactPhone() { return contactPhone; }

    /** @param contactPhone the contact phone to set */
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }

    /** @return the widget public key */
    public String getWidgetPublicKey() { return widgetPublicKey; }

    /** @param widgetPublicKey the widget public key to set */
    public void setWidgetPublicKey(String widgetPublicKey) { this.widgetPublicKey = widgetPublicKey; }

    /** @return the allowed origins */
    public List<String> getAllowedOrigins() { return allowedOrigins; }

    /** @param allowedOrigins the allowed origins to set */
    public void setAllowedOrigins(List<String> allowedOrigins) { this.allowedOrigins = allowedOrigins; }

    /** @return the brand config */
    public Map<String,Object> getBrandConfig() { return brandConfig; }

    /** @param brandConfig the brand config to set */
    public void setBrandConfig(Map<String,Object> brandConfig) { this.brandConfig = brandConfig; }

    /** @return the payment mode */
    public PaymentMode getPaymentMode() { return paymentMode; }

    /** @param paymentMode the payment mode to set */
    public void setPaymentMode(PaymentMode paymentMode) { this.paymentMode = paymentMode; }

    /** @return the stripe publishable key */
    public String getStripePublishableKey() { return stripePublishableKey; }

    /** @param stripePublishableKey the stripe publishable key to set */
    public void setStripePublishableKey(String stripePublishableKey) { this.stripePublishableKey = stripePublishableKey; }

    /** @return the stripe secret encrypted */
    public String getStripeSecretEncrypted() { return stripeSecretEncrypted; }

    /** @param stripeSecretEncrypted the stripe secret encrypted to set */
    public void setStripeSecretEncrypted(String stripeSecretEncrypted) { this.stripeSecretEncrypted = stripeSecretEncrypted; }

    /** @return the stripe webhook secret encrypted */
    public String getStripeWebhookSecretEncrypted() { return stripeWebhookSecretEncrypted; }

    /** @param stripeWebhookSecretEncrypted the stripe webhook secret encrypted to set */
    public void setStripeWebhookSecretEncrypted(String stripeWebhookSecretEncrypted) { this.stripeWebhookSecretEncrypted = stripeWebhookSecretEncrypted; }

    /** @return the paystack public key */
    public String getPaystackPublicKey() { return paystackPublicKey; }

    /** @param paystackPublicKey the paystack public key to set */
    public void setPaystackPublicKey(String paystackPublicKey) { this.paystackPublicKey = paystackPublicKey; }

    /** @return the paystack secret encrypted */
    public String getPaystackSecretEncrypted() { return paystackSecretEncrypted; }

    /** @param paystackSecretEncrypted the paystack secret encrypted to set */
    public void setPaystackSecretEncrypted(String paystackSecretEncrypted) { this.paystackSecretEncrypted = paystackSecretEncrypted; }

    /** @return the deposit percent */
    public int getDepositPercent() { return depositPercent; }

    /** @param depositPercent the deposit percent to set */
    public void setDepositPercent(int depositPercent) { this.depositPercent = depositPercent; }

    /** @return the tax percent */
    public BigDecimal getTaxPercent() { return taxPercent; }

    /** @param taxPercent the tax percent to set */
    public void setTaxPercent(BigDecimal taxPercent) { this.taxPercent = taxPercent; }

    /** @return the hold ttl minutes */
    public int getHoldTtlMinutes() { return holdTtlMinutes; }

    /** @param holdTtlMinutes the hold ttl minutes to set */
    public void setHoldTtlMinutes(int holdTtlMinutes) { this.holdTtlMinutes = holdTtlMinutes; }

    /** @return the ota commission baseline percent */
    public BigDecimal getOtaCommissionBaselinePercent() { return otaCommissionBaselinePercent; }

    /** @param otaCommissionBaselinePercent the ota commission baseline percent to set */
    public void setOtaCommissionBaselinePercent(BigDecimal otaCommissionBaselinePercent) { this.otaCommissionBaselinePercent = otaCommissionBaselinePercent; }

    /** @return the check in time */
    public String getCheckInTime() { return checkInTime; }

    /** @param checkInTime the check in time to set */
    public void setCheckInTime(String checkInTime) { this.checkInTime = checkInTime; }

    /** @return the check out time */
    public String getCheckOutTime() { return checkOutTime; }

    /** @param checkOutTime the check out time to set */
    public void setCheckOutTime(String checkOutTime) { this.checkOutTime = checkOutTime; }

    /** @return the is active */
    public boolean isActive() { return isActive; }

    /** @param isActive the is active to set */
    public void setActive(boolean isActive) { this.isActive = isActive; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }

    /** @return the updated at */
    public Instant getUpdatedAt() { return updatedAt; }
}
