package br.com.fusionlf.ecm.company.web.internal.dto;

import br.com.fusionlf.ecm.company.api.domain.CompanyPlan;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.domain.TaxRegime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;
import java.util.UUID;

public class CompanySaveDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 153808828770219350L;

    private UUID id;

    @NotBlank(message = "legalName is required")
    @Size(min = 2, max = 255, message = "legalName size 2..255")
    private String legalName;

    @NotBlank(message = "tradeName is required")
    @Size(min = 2, max = 255, message = "tradeName size 2..255")
    private String tradeName;

    @NotBlank(message = "document is required")
    private String document;

    @Pattern(regexp = "^[a-z0-9-]{3,64}$", message = "slug must match ^[a-z0-9-]{3,64}$")
    private String slug;

    private CompanyStatus status;

    private CompanyType type;

    @Email(message = "mainEmail must be valid email")
    private String mainEmail;

    private String phone;

    private String cellPhone;

    @Valid
    private AddressDTO address;

    @Pattern(regexp = "^https://.*", message = "website must start with https://")
    @Size(max = 512, message = "website max 512")
    private String website;

    @Size(max = 1000, message = "description max 1000")
    private String description;

    @Size(max = 100, message = "industry max 100")
    private String industry;

    @Size(max = 64, message = "timezone max 64")
    private String timezone;

    @Size(max = 16, message = "locale max 16")
    private String locale;

    private Integer maxUsers;

    private Integer maxDocuments;

    private Long maxStorageBytes;

    private Long storageQuotaBytes;

    private UUID logoStorageId;

    private Map<String, Object> settings;

    @Size(max = 32, message = "stateRegistration max 32")
    private String stateRegistration;

    @Size(max = 32, message = "municipalRegistration max 32")
    private String municipalRegistration;

    private TaxRegime taxRegime;

    private CompanyPlan plan;

    public CompanySaveDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getLegalName() {
        return legalName;
    }

    public void setLegalName(String legalName) {
        this.legalName = legalName;
    }

    public String getTradeName() {
        return tradeName;
    }

    public void setTradeName(String tradeName) {
        this.tradeName = tradeName;
    }

    public String getDocument() {
        return document;
    }

    public void setDocument(String document) {
        this.document = document;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public CompanyStatus getStatus() {
        return status;
    }

    public void setStatus(CompanyStatus status) {
        this.status = status;
    }

    public CompanyType getType() {
        return type;
    }

    public void setType(CompanyType type) {
        this.type = type;
    }

    public String getMainEmail() {
        return mainEmail;
    }

    public void setMainEmail(String mainEmail) {
        this.mainEmail = mainEmail;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getCellPhone() {
        return cellPhone;
    }

    public void setCellPhone(String cellPhone) {
        this.cellPhone = cellPhone;
    }

    public AddressDTO getAddress() {
        return address;
    }

    public void setAddress(AddressDTO address) {
        this.address = address;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getIndustry() {
        return industry;
    }

    public void setIndustry(String industry) {
        this.industry = industry;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getLocale() {
        return locale;
    }

    public void setLocale(String locale) {
        this.locale = locale;
    }

    public Integer getMaxUsers() {
        return maxUsers;
    }

    public void setMaxUsers(Integer maxUsers) {
        this.maxUsers = maxUsers;
    }

    public Integer getMaxDocuments() {
        return maxDocuments;
    }

    public void setMaxDocuments(Integer maxDocuments) {
        this.maxDocuments = maxDocuments;
    }

    public Long getMaxStorageBytes() {
        return maxStorageBytes;
    }

    public void setMaxStorageBytes(Long maxStorageBytes) {
        this.maxStorageBytes = maxStorageBytes;
    }

    public Long getStorageQuotaBytes() {
        return storageQuotaBytes;
    }

    public void setStorageQuotaBytes(Long storageQuotaBytes) {
        this.storageQuotaBytes = storageQuotaBytes;
    }

    public UUID getLogoStorageId() {
        return logoStorageId;
    }

    public void setLogoStorageId(UUID logoStorageId) {
        this.logoStorageId = logoStorageId;
    }

    public Map<String, Object> getSettings() {
        return settings;
    }

    public void setSettings(Map<String, Object> settings) {
        this.settings = settings;
    }

    public String getStateRegistration() {
        return stateRegistration;
    }

    public void setStateRegistration(String stateRegistration) {
        this.stateRegistration = stateRegistration;
    }

    public String getMunicipalRegistration() {
        return municipalRegistration;
    }

    public void setMunicipalRegistration(String municipalRegistration) {
        this.municipalRegistration = municipalRegistration;
    }

    public TaxRegime getTaxRegime() {
        return taxRegime;
    }

    public void setTaxRegime(TaxRegime taxRegime) {
        this.taxRegime = taxRegime;
    }

    public CompanyPlan getPlan() {
        return plan;
    }

    public void setPlan(CompanyPlan plan) {
        this.plan = plan;
    }
}
