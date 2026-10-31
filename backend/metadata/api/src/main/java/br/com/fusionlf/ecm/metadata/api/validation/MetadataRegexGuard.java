package br.com.fusionlf.ecm.metadata.api.validation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Guarda anti-ReDoS do {@code regex} declarado pelo cliente, executada no write da definicao
 * ({@code 422}) e nunca no upload.
 *
 * <p>Quatro camadas: (1) tamanho de ate 200 caracteres apos {@code trim}; (2) compilacao em
 * {@link Pattern}; (3) recusa estrutural de grupo quantificado cujo corpo tem quantificador ou
 * alternancia; (4) sonda com deadline de {@value #PROBE_DEADLINE_MS} ms <strong>cumulativo para as
 * seis entradas</strong> de {@link #PROBE_INPUTS} — nao por entrada.</p>
 *
 * <p>A denylist e estrutural, nunca por substring: {@code (a?)+$} e {@code (a{2})+$} sao
 * recusados. Residual declarado: encadeamento de quantificadores sobrepostos no nivel superior
 * (ex. {@code .*.*.*=}) passa pela denylist e so a sonda tenta pega-lo; falsos positivos
 * estruturais ({@code (\+)+}, {@code [+]+}) sao aceitos. A guarda erra para o lado do {@code 422},
 * nunca para o de permitir.</p>
 *
 * <p><strong>Residual dependente do alfabeto (declarado, com teste que o expoe):</strong> as seis
 * sondas sao compostas apenas de {@code 'a'}, {@code 'b'} e {@code '!'} — nenhuma entrada tem
 * digito — logo um encadeamento de nivel superior sobre alfabeto numerico
 * ({@code \d*\d*\d*=}, {@code [0-9]*[0-9]*[0-9]*=}) atravessa denylist e sonda sem ser exercitado
 * ({@code MetadataRegexGuardTest.whenDigitChain_thenGuardAccepts_documentedAlphabetDependentResidual}).
 * O custo no upload e de 16-24 ms por valor de 200 caracteres e cresce de forma cubica no tamanho
 * do valor, que nao tem teto neste ciclo ({@code RNF-MR-05}).</p>
 */
public final class MetadataRegexGuard {

    public static final long PROBE_DEADLINE_MS = 50;

    static final int MAX_LENGTH = 200;

    static final String REPEATED_A = "a".repeat(64);
    static final String REPEATED_A_MISS = "a".repeat(64) + "!";
    static final String ALTERNATION = "ab".repeat(32);
    static final String OPTIONAL_MISS = "a".repeat(24) + "b";
    static final String EXACT_QUANTIFIER_MISS = "a".repeat(31) + "b";
    static final String OVERLAP_CHAIN = "a".repeat(200) + "!";

    static final List<String> PROBE_INPUTS = List.of(
            REPEATED_A,
            REPEATED_A_MISS,
            ALTERNATION,
            OPTIONAL_MISS,
            EXACT_QUANTIFIER_MISS,
            OVERLAP_CHAIN);

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private static final String WARMUP_REGEX = ".*.*.*x";

    private static final int WARMUP_ITERATIONS = 4;

    private static final AtomicBoolean WARMED = new AtomicBoolean();

    private static final Object WARM_LOCK = new Object();

    private MetadataRegexGuard() {
    }

    /**
     * Aquecimento de custo fixo e conhecido (literais, sem entrada de cliente): sem ele a primeira
     * execucao de um padrao paga a interpretacao dos nos do motor (medido em ~150 ms contra ~9 ms
     * depois do JIT) e o deadline de 50 ms mediria a JVM, nao o padrao submetido.
     *
     * <p>Init idempotente, nunca {@code static} bloqueante: uma falha aqui degrada para "sem
     * aquecimento" em vez de inutilizar a classe ({@code ExceptionInInitializerError} seguido de
     * {@code NoClassDefFoundError} em todo uso posterior).</p>
     */
    private static void ensureWarmed() {
        if (WARMED.get()) {
            return;
        }
        synchronized (WARM_LOCK) {
            if (WARMED.get()) {
                return;
            }
            try {
                warmUp();
            } catch (RuntimeException ignored) {
                // Degrada para "sem aquecimento": a classe continua utilizavel.
            } finally {
                WARMED.set(true);
            }
        }
    }

    private static void warmUp() {
        Pattern pattern = Pattern.compile(WARMUP_REGEX);
        for (int iteration = 0; iteration < WARMUP_ITERATIONS; iteration++) {
            for (String input : PROBE_INPUTS) {
                pattern.matcher(new DeadlineCharSequence(input, Long.MAX_VALUE)).matches();
            }
        }
    }

    public static boolean reject(String regex) {
        ensureWarmed();
        if (regex == null) {
            return true;
        }
        String trimmed = regex.trim();
        if (trimmed.length() > MAX_LENGTH) {
            return true;
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(trimmed);
        } catch (PatternSyntaxException e) {
            return true;
        }
        if (structuralReject(trimmed)) {
            return true;
        }
        try {
            probe(pattern, System.nanoTime() + PROBE_DEADLINE_MS * NANOS_PER_MILLI);
        } catch (ProbeTimeoutException e) {
            return true;
        }
        return false;
    }

    static void probe(Pattern pattern, long deadlineNanos) {
        for (String input : PROBE_INPUTS) {
            pattern.matcher(new DeadlineCharSequence(input, deadlineNanos)).matches();
        }
    }

    /**
     * Exposed for test only — NOT part of the public contract. {@code reject()} is the contract.
     */
    static boolean structuralReject(String regex) {
        Deque<Integer> openGroups = new ArrayDeque<>();
        int index = 0;
        while (index < regex.length()) {
            char current = regex.charAt(index);
            if (current == '\\') {
                index += 2;
                continue;
            }
            if (current == '[') {
                index = skipCharClass(regex, index);
                continue;
            }
            if (current == '(') {
                openGroups.push(index);
                index++;
                continue;
            }
            if (current == ')' && !openGroups.isEmpty()) {
                int start = openGroups.pop();
                if (followedByQuantifier(regex, index + 1)
                        && bodyHasQuantifierOrAlternation(regex, start + 1, index)) {
                    return true;
                }
            }
            index++;
        }
        return false;
    }

    private static boolean followedByQuantifier(String regex, int index) {
        if (index >= regex.length()) {
            return false;
        }
        char next = regex.charAt(index);
        return next == '*' || next == '+' || next == '?' || next == '{';
    }

    private static boolean bodyHasQuantifierOrAlternation(String regex, int from, int to) {
        int index = skipGroupPrefix(regex, from, to);
        while (index < to) {
            char current = regex.charAt(index);
            if (current == '\\') {
                index += 2;
                continue;
            }
            if (current == '[') {
                index = skipCharClass(regex, index);
                continue;
            }
            if (current == '(') {
                index = skipGroupPrefix(regex, index + 1, to);
                continue;
            }
            if (current == '*' || current == '+' || current == '?' || current == '{' || current == '|') {
                return true;
            }
            index++;
        }
        return false;
    }

    private static int skipGroupPrefix(String regex, int index, int limit) {
        if (index >= limit || regex.charAt(index) != '?') {
            return index;
        }
        int marker = index + 1;
        if (marker >= limit) {
            return index;
        }
        char next = regex.charAt(marker);
        if (next == ':' || next == '=' || next == '!' || next == '>') {
            return marker + 1;
        }
        if (next == '<') {
            int close = regex.indexOf('>', marker);
            if (close >= 0 && close < limit) {
                return close + 1;
            }
        }
        return index;
    }

    private static int skipCharClass(String regex, int index) {
        int cursor = index + 1;
        int length = regex.length();
        if (cursor < length && regex.charAt(cursor) == '^') {
            cursor++;
        }
        if (cursor < length && regex.charAt(cursor) == ']') {
            cursor++;
        }
        while (cursor < length) {
            char current = regex.charAt(cursor);
            if (current == '\\') {
                cursor += 2;
                continue;
            }
            if (current == ']') {
                return cursor + 1;
            }
            cursor++;
        }
        return length;
    }

    static final class ProbeTimeoutException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    private static final class DeadlineCharSequence implements CharSequence {

        private static final int DEADLINE_MASK = 0xFFF;

        private final String value;
        private final long deadlineNanos;
        private int accesses;

        private DeadlineCharSequence(String value, long deadlineNanos) {
            this.value = value;
            this.deadlineNanos = deadlineNanos;
        }

        @Override
        public int length() {
            return value.length();
        }

        @Override
        public char charAt(int index) {
            int access = ++accesses;
            if ((access == 1 || (access & DEADLINE_MASK) == 0)
                    && System.nanoTime() - deadlineNanos > 0) {
                throw new ProbeTimeoutException();
            }
            return value.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return value.subSequence(start, end);
        }

        @Override
        public String toString() {
            return value;
        }
    }
}
