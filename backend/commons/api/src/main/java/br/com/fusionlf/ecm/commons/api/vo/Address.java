package br.com.fusionlf.ecm.commons.api.vo;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

public record Address(
    String street,
    String number,
    String complement,
    String neighborhood,
    String city,
    String state,
    String zipCode
) {
    public Address {
        if (street == null || street.isBlank()) throw new DomainException("Rua é obrigatória");
        if (city == null || city.isBlank()) throw new DomainException("Cidade é obrigatória");
        if (state == null || state.isBlank()) throw new DomainException("Estado é obrigatório");
        if (zipCode == null || zipCode.isBlank()) throw new DomainException("CEP é obrigatório");
    }

    public static Address of(String street, String number, String complement, String neighborhood, String city, String state, String zipCode) {
        return new Address(street, number, complement, neighborhood, city, state, zipCode);
    }
}
