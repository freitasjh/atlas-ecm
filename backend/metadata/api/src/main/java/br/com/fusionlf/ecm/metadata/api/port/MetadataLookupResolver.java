package br.com.fusionlf.ecm.metadata.api.port;

import java.util.UUID;

/**
 * Porta invertida: o dominio de metadado pergunta se um alvo pode ser referenciado por um campo
 * de lookup, sem conhecer o modulo de conteudo nem o resolvedor de ACL.
 *
 * <p>As quatro causas de recusa colapsam em {@code false} e produzem o mesmo
 * {@code LOOKUP_NOT_FOUND}: alvo inexistente, alvo de outro tenant, alvo de tipo diferente do
 * declarado em {@code lookupTypeId} e alvo sem {@code READ} para o sujeito corrente. Nunca
 * {@code 403} — a recusa e indistinguivel entre as quatro causas.</p>
 *
 * <p>Alvo soft-deleted nao e recusado por esta porta: o filtro de {@code deleted_at} fica fora
 * da leitura feita por ela.</p>
 */
@FunctionalInterface
public interface MetadataLookupResolver {

    boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId);
}
