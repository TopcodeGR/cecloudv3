package gr.cecloud.manufacturer;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** The tenant: a machinery manufacturer served by the consultancy (legacy {@code account}). */
@Entity
@Table(name = "manufacturer")
public class Manufacturer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Appears in QR-code URLs; for migrated rows it is the legacy account.userid, so printed codes keep working. */
    private UUID publicId;

    private String businessName;
    private String vatNumber = "";
    private String taxOffice = "";
    private String country = "";
    private String city = "";
    private String postalCode = "";
    private String street = "";
    private String streetNumber = "";
    private String phone = "";
    private String language = "el";
    private String logoKey;
    private String logoContentType;
    private String signatureKey;
    private String signatureContentType;
    private boolean termsAccepted;
    private Instant termsAcceptedAt;
    private Long legacyId;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();

    protected Manufacturer() {
    }

    public Manufacturer(String businessName) {
        this.publicId = UUID.randomUUID();
        this.businessName = businessName;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public void acceptTerms(Instant now) {
        termsAccepted = true;
        termsAcceptedAt = now;
    }

    public void setLogo(String key, String contentType) {
        this.logoKey = key;
        this.logoContentType = contentType;
    }

    public void setSignature(String key, String contentType) {
        this.signatureKey = key;
        this.signatureContentType = contentType;
    }

    public void updateProfile(String businessName, String vatNumber, String taxOffice, String country, String city,
                              String postalCode, String street, String streetNumber, String phone, String language) {
        this.businessName = businessName;
        this.vatNumber = vatNumber;
        this.taxOffice = taxOffice;
        this.country = country;
        this.city = city;
        this.postalCode = postalCode;
        this.street = street;
        this.streetNumber = streetNumber;
        this.phone = phone;
        this.language = language;
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public String getBusinessName() {
        return businessName;
    }

    public String getVatNumber() {
        return vatNumber;
    }

    public String getTaxOffice() {
        return taxOffice;
    }

    public String getCountry() {
        return country;
    }

    public String getCity() {
        return city;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public String getStreet() {
        return street;
    }

    public String getStreetNumber() {
        return streetNumber;
    }

    public String getPhone() {
        return phone;
    }

    public String getLanguage() {
        return language;
    }

    public String getLogoKey() {
        return logoKey;
    }

    public String getLogoContentType() {
        return logoContentType;
    }

    public String getSignatureKey() {
        return signatureKey;
    }

    public String getSignatureContentType() {
        return signatureContentType;
    }

    public boolean isTermsAccepted() {
        return termsAccepted;
    }

    public Instant getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    public Long getLegacyId() {
        return legacyId;
    }
}
