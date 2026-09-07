package br.com.fusionlf.ecm.registration.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.io.Serial;
import java.io.Serializable;

public class RegistrationAddressDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "Street is required")
    @Size(max = 255, message = "Street max 255")
    private String street;

    @Size(max = 32, message = "Number max 32")
    private String number;

    @Size(max = 255, message = "Complement max 255")
    private String complement;

    @Size(max = 255, message = "Neighborhood max 255")
    private String neighborhood;

    @NotBlank(message = "City is required")
    @Size(max = 128, message = "City max 128")
    private String city;

    @NotBlank(message = "State is required")
    @Size(max = 64, message = "State max 64")
    private String state;

    @NotBlank(message = "ZipCode is required")
    @Size(max = 16, message = "ZipCode max 16")
    private String zipCode;

    @Size(max = 64, message = "Country max 64")
    private String country;

    public RegistrationAddressDTO() {
    }

    public String getStreet() {
        return street;
    }

    public void setStreet(String street) {
        this.street = street;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public String getComplement() {
        return complement;
    }

    public void setComplement(String complement) {
        this.complement = complement;
    }

    public String getNeighborhood() {
        return neighborhood;
    }

    public void setNeighborhood(String neighborhood) {
        this.neighborhood = neighborhood;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getZipCode() {
        return zipCode;
    }

    public void setZipCode(String zipCode) {
        this.zipCode = zipCode;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }
}
