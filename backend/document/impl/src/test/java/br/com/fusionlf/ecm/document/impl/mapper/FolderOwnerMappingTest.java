package br.com.fusionlf.ecm.document.impl.mapper;

import br.com.fusionlf.ecm.document.api.converter.FolderConverter;
import br.com.fusionlf.ecm.document.api.domain.Folder;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.fake.FolderFake;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * UT-L0-01 (feature 022, lote L0) — mapeamento da coluna de dono
 * ({@code folders.owner_company_user_id}) entre {@link FolderEntity} e o VO {@link Folder}.
 *
 * <p>Além do round-trip com dono presente e dono nulo, fixa a semântica de D-B: {@code null} significa
 * <strong>pasta corporativa</strong>, <em>não</em> "área pessoal inválida". O teste quebra se essa
 * semântica for invertida (isto é, se {@code null} passar a ser tratado como estado inválido ou como
 * área pessoal), porque as asserções de {@link #nullOwnerMeansCorporateFolderAndNeverAnInvalidPersonalArea()}
 * e {@link #personalFolderIsExactlyTheNonNullOwnerPredicate()} medem a negação do predicado, não a sua
 * ausência.</p>
 */
class FolderOwnerMappingTest {

    private final FolderDomainMapper mapper = FolderDomainMapper.of();

    @Nested
    @DisplayName("round-trip entity -> domain -> entity")
    class RoundTrip {

        @Test
        @DisplayName("whenOwnerPresent_thenDomainCarriesTheSameOwner")
        void whenOwnerPresent_thenDomainCarriesTheSameOwner() {
            UUID owner = UUID.randomUUID();
            FolderEntity entity = FolderFake.fakeEntity(null, "/root/", 1);
            entity.setOwnerCompanyUserId(owner);

            Folder folder = mapper.toDomain(entity);

            assertThat(folder.getOwnerCompanyUserId()).isEqualTo(owner);
        }

        @Test
        @DisplayName("whenOwnerAbsent_thenDomainOwnerIsNull")
        void whenOwnerAbsent_thenDomainOwnerIsNull() {
            FolderEntity entity = FolderFake.fakeEntity(null, "/root/", 1);
            entity.setOwnerCompanyUserId(null);

            Folder folder = mapper.toDomain(entity);

            assertThat(folder.getOwnerCompanyUserId()).isNull();
        }

        @Test
        @DisplayName("whenDomainHasOwner_thenCopyToEntityWritesIt")
        void whenDomainHasOwner_thenCopyToEntityWritesIt() {
            UUID owner = UUID.randomUUID();
            Folder domain = FolderFake.fakeDomain(null);
            domain.setOwnerCompanyUserId(owner);
            FolderEntity target = new FolderEntity();

            mapper.copyToEntity(domain, target);

            assertThat(target.getOwnerCompanyUserId()).isEqualTo(owner);
        }

        @Test
        @DisplayName("whenDomainHasNoOwner_thenCopyToEntityWritesNull")
        void whenDomainHasNoOwner_thenCopyToEntityWritesNull() {
            Folder domain = FolderFake.fakeDomain(null);
            domain.setOwnerCompanyUserId(null);
            FolderEntity target = new FolderEntity();
            target.setOwnerCompanyUserId(UUID.randomUUID());

            mapper.copyToEntity(domain, target);

            assertThat(target.getOwnerCompanyUserId())
                    .as("a pasta corporativa sobrescreve qualquer dono residual: null limpa, nao preserva")
                    .isNull();
        }
    }

    @Nested
    @DisplayName("FolderConverter (api)")
    class ApiConverter {

        @Test
        @DisplayName("whenOwnerPresent_thenCopyPreservesIt")
        void whenOwnerPresent_thenCopyPreservesIt() {
            UUID owner = UUID.randomUUID();
            Folder source = FolderFake.fakeDomain(null);
            source.setOwnerCompanyUserId(owner);

            Folder copy = FolderConverter.of().copy(source);

            assertThat(copy.getOwnerCompanyUserId()).isEqualTo(owner);
        }

        @Test
        @DisplayName("whenOwnerAbsent_thenCopyKeepsNull")
        void whenOwnerAbsent_thenCopyKeepsNull() {
            Folder source = FolderFake.fakeDomain(null);
            source.setOwnerCompanyUserId(null);

            Folder copy = FolderConverter.of().copy(source);

            assertThat(copy.getOwnerCompanyUserId()).isNull();
        }
    }

    @Test
    @DisplayName("nullOwnerMeansCorporateFolderAndNeverAnInvalidPersonalArea")
    void nullOwnerMeansCorporateFolderAndNeverAnInvalidPersonalArea() {
        FolderEntity corporate = FolderFake.fakeEntity(null, "/root/", 1);
        corporate.setCode(FolderCode.CUSTOM);
        corporate.setOwnerCompanyUserId(null);

        Folder folder = mapper.toDomain(corporate);

        assertThatCode(() -> mapper.toDomain(corporate))
                .as("dono nulo e um estado legitimo: a raiz e toda pasta corporativa tem dono nulo")
                .doesNotThrowAnyException();
        assertThat(folder.getCode()).isEqualTo(FolderCode.CUSTOM);
        assertThat(folder.getOwnerCompanyUserId()).isNull();
        assertThat(folder.isPersonalFolder())
                .as("dono nulo = pasta corporativa comum; nunca 'area pessoal invalida'")
                .isFalse();
    }

    @Test
    @DisplayName("personalFolderIsExactlyTheNonNullOwnerPredicate")
    void personalFolderIsExactlyTheNonNullOwnerPredicate() {
        Folder personal = FolderFake.fakeDomain(null);
        personal.setOwnerCompanyUserId(UUID.randomUUID());
        Folder corporate = FolderFake.fakeDomain(null);
        corporate.setOwnerCompanyUserId(null);

        assertThat(personal.isPersonalFolder()).isTrue();
        assertThat(corporate.isPersonalFolder()).isFalse();

        // O predicado e o unico discriminador (D-B): vale para qualquer code, inclusive a raiz.
        Folder rootAsPersonal = FolderFake.fakeDomain(null);
        rootAsPersonal.setCode(FolderCode.ROOT);
        rootAsPersonal.setOwnerCompanyUserId(UUID.randomUUID());
        assertThat(rootAsPersonal.isPersonalFolder())
                .as("o discriminador de D-B e owner IS NOT NULL, nao code")
                .isTrue();
    }
}
