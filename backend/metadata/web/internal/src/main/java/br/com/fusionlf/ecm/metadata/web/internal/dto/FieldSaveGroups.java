package br.com.fusionlf.ecm.metadata.web.internal.dto;

import jakarta.validation.groups.Default;

/**
 * Grupos de validacao do {@link FieldSaveDTO} (SPEC §3.6.1, assinatura congelada).
 *
 * <p>{@code POST} valida apenas {@link Default} (permissivo: a omissao dos 4 campos novos cai no
 * default do ADR §3.6, aplicado pelo mapper). {@code PUT} valida {@link Update}, que <b>herda</b>
 * {@code Default} — as constraints existentes continuam valendo nos dois verbos e os 4 campos
 * passam a ser obrigatorios so na substituicao total.</p>
 *
 * <p>Motivo do wrapper: primitivo nao distingue "ausente" de {@code false}; no {@code PUT} isso
 * viraria desligamento silencioso de {@code searchable} ou {@code 409} espurio em {@code multi}.</p>
 */
public interface FieldSaveGroups {

    interface Update extends Default {
    }
}
