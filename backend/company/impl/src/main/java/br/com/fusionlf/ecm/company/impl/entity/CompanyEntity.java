package br.com.fusionlf.ecm.company.impl.entity;

import br.com.fusionlf.atlas.ecm.impl.entity.BaseEntity;
import br.com.fusionlf.ecm.company.api.domain.CompanyPlan;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.domain.TaxRegime;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serial;
import java.util.UUID;

@Entity
@Table(name = "company")
public class CompanyEntity extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 600494710987448925L;

    @Column(name = "legal_name", nullable = false)
    private String legalName;

    @Column(name = "trade_name", nullable = false)
    private String tradeName;

    @Column(name = "document", nullable = false)
    private String document;

    @Column(name = "slug", nullable = false, updatable = false, length = 64)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CompanyStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 32)
    private CompanyType type;

    @Column(name = "main_email", nullable = false)
    private String mainEmail;

    @Column(name = "phone", length = 32)
    private String phone;

    @Column(name = "cell_phone", length = 32)
    private String cellPhone;

    @Column(name = "address_json", nullable = false)
    @JdbcTypeCode(SqlTypes.JSON)
    private String addressJson;

    @Column(name = "website", length = 512)
    private String website;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "industry", length = 100)
    private String industry;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "locale", nullable = false, length = 16)
    private String locale;

    @Column(name = "max_users")
    private Integer maxUsers;

    @Column(name = "max_documents")
    private Integer maxDocuments;

    @Column(name = "storage_quota_bytes")
    private Long storageQuotaBytes;

    @Column(name = "logo_storage_id")
    private UUID logoStorageId;

    @Column(name = "settings")
    @JdbcTypeCode(SqlTypes.JSON)
    private String settings;

    @Column(name = "state_registration", length = 32)
    private String stateRegistration;

    @Column(name = "municipal_registration", length = 32)
    private String municipalRegistration;

    @Enumerated(EnumType.STRING)
    @Column(name = "tax_regime", length = 32)
    private TaxRegime taxRegime;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan", length = 32)
    private CompanyPlan plan;

    @Column(name = "created_by")
    private UUID createdBy;

    public CompanyEntity() {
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

    public String getAddressJson() {
        return addressJson;
    }

    public void setAddressJson(String addressJson) {
        this.addressJson = addressJson;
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

    public String getSettings() {
        return settings;
    }

    public void setSettings(String settings) {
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

    public UUID getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UUID createdBy) {
        this.createdBy = createdBy;
    }

    // Legacy BaseEntity alias for compatibility
    public String getName() {
        return tradeName;
    }

    public void setName(String name) {
        this.tradeName = name;
    }
}
