package br.com.fusionlf.ecm.bootstrap.it.ops;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-07 / BE-03 a BE-04 (casos (c), (d), (e), (f), (g), (h)): sobe o compose
 * on-premise de verdade, com projeto e porta isolados e segredos efemerios.
 * Nao usa Spring, Testcontainers nem AbstractIT: o alvo e o pacote entregue.
 */
@DisplayName("C-07: smoke do pacote on-premise (compose real)")
class OnPremSmokeIT {

    private String projectName;
    private int httpPort;
    private Map<String, String> secrets;

    @BeforeEach
    void setUp() {
        projectName = uniqueProjectName();
        httpPort = freePort();
        secrets = ephemeralSecrets();
    }

    @AfterEach
    void tearDown() {
        if (projectName == null || secrets == null) {
            return;
        }
        CommandResult down = composeDown();
        assertThat(down.exitCode())
                .as("cleanup obrigatorio down -v falhou (exit=%d): %s", down.exitCode(), down.redacted(secrets))
                .isZero();
        assertNoResidue();
    }

    @Test
    @DisplayName("BE-03 (c): banco vazio sobe, health fica UP e Flyway aplica 44 migrations ate v20261218002")
    void stackStartsHealthyAndAppliesFortyThreeMigrations() {
        CommandResult up = composeUp();
        assertThat(up.exitCode())
                .as("docker compose up -d --build --wait falhou (exit=%d): %s", up.exitCode(), up.redacted(secrets))
                .isZero();
        assertNoSecretLeak(up);

        String health = awaitHealthyActuator();
        assertThat(health)
                .as("o actuator precisa responder UP antes de qualquer chamada de dominio")
                .contains("\"status\":\"UP\"");
        assertRuntimeLoggingPresentInContainer();

        String[] columns = migrationRow().split("\\|", -1);
        assertThat(columns)
                .as("a consulta de flyway_schema_history deve devolver total, sucessos e versao terminal")
                .hasSize(3);
        assertThat(columns[0].trim()).as("total de migrations aplicadas").isEqualTo("44");
        assertThat(columns[1].trim()).as("migrations bem-sucedidas").isEqualTo("44");
        assertThat(columns[2].trim()).as("migration terminal deve ser v20261218002").isEqualTo("20261218002");
    }

    @Test
    @DisplayName("BE-03 (g): compose config sem segredos falha rapido, nomeando as tres variaveis obrigatorias")
    void missingSecretsFailFastWithoutStartingAnything() {
        Map<String, String> withoutSecrets = new HashMap<>(System.getenv());
        withoutSecrets.remove("POSTGRES_PASSWORD");
        withoutSecrets.remove("SPRING_DATASOURCE_PASSWORD");
        withoutSecrets.remove("JWT_PRIVATE_KEY");
        withoutSecrets.remove("JWT_PUBLIC_KEY");

        CommandResult config = composeConfig(withoutSecrets);
        assertThat(config.exitCode())
                .as("docker compose config --quiet sem segredos precisa falhar (exit=%d)", config.exitCode())
                .isNotZero();
        assertThat(redact(config.output(), secrets))
                .as("a falha deve nomear cada variavel obrigatoria, sem imprimir valores")
                .contains("POSTGRES_PASSWORD", "JWT_PRIVATE_KEY", "JWT_PUBLIC_KEY");
        assertNoSecretLeak(config);
    }

    @Test
    @DisplayName("BE-03 (h): down -v e idempotente, nao deixa residuo e o mesmo projeto volta do zero")
    void cleanupIsIdempotentAndLeavesNoResidue() {
        CommandResult firstUp = composeUp();
        assertThat(firstUp.exitCode())
                .as("primeira subida falhou (exit=%d): %s", firstUp.exitCode(), firstUp.redacted(secrets))
                .isZero();
        assertThat(awaitHealthyActuator()).contains("\"status\":\"UP\"");

        CommandResult firstDown = composeDown();
        assertThat(firstDown.exitCode())
                .as("primeiro down -v falhou (exit=%d): %s", firstDown.exitCode(), firstDown.redacted(secrets))
                .isZero();
        assertNoResidue();

        CommandResult secondDown = composeDown();
        assertThat(secondDown.exitCode())
                .as("segundo down -v deve ser idempotente (exit=%d): %s", secondDown.exitCode(), secondDown.redacted(secrets))
                .isZero();
        assertNoResidue();

        CommandResult secondUp = composeUp();
        assertThat(secondUp.exitCode())
                .as("segunda subida com o mesmo projeto falhou (exit=%d): %s", secondUp.exitCode(), secondUp.redacted(secrets))
                .isZero();
        assertThat(awaitHealthyActuator()).contains("\"status\":\"UP\"");

        String[] columns = migrationRow().split("\\|", -1);
        assertThat(columns).hasSize(3);
        assertThat(columns[0].trim()).as("o volume recriado comeca vazio e recebe 44 migrations").isEqualTo("44");
        assertThat(columns[2].trim()).as("a segunda subida termina na mesma migration").isEqualTo("20261218002");
    }

    @Test
    @DisplayName("BE-04 (d): registro, login real, criacao de pasta e upload com o token do login")
    void adminRegistersLogsInCreatesFolderAndUploadsDocument() {
        assertThat(composeUp().exitCode())
                .as("a subida do compose para o fluxo administrativo falhou")
                .isZero();
        assertThat(awaitHealthyActuator()).contains("\"status\":\"UP\"");

        String suffix = uniqueSuffix();
        ApiResponse registration = postJson("/internal/registrations", registrationBody(suffix), null);
        assertThat(registration.status())
                .as("registro publico do administrador inicial deve responder 201")
                .isEqualTo(201);
        assertThat(jsonArray("roles", registration.body())).contains("COMPANY_ADMIN");
        String companyId = jsonField("companyId", registration.body());
        assertThat(companyId.length()).as("o registro precisa devolver companyId para o login").isGreaterThan(20);
        assertThat(jsonField("accessToken", registration.body()).length())
                .as("o registro devolve JWT, mas o fluxo nao pode usar esse token como atalho")
                .isGreaterThan(20);

        ApiResponse login = postJson("/internal/auth/login", loginBody(suffix, companyId), null);
        assertThat(login.status())
                .as("login real com companyId deve responder 200")
                .isEqualTo(200);
        assertThat(jsonArray("roles", login.body())).contains("COMPANY_ADMIN");
        String loginToken = jsonField("accessToken", login.body());
        assertThat(loginToken.length()).as("o login precisa devolver JWT utilizavel").isGreaterThan(20);

        String folderName = "smoke-" + suffix;
        ApiResponse folder = postJson("/internal/folders", folderBody(folderName), loginToken);
        assertThat(folder.status())
                .as("criacao de pasta com o token do login deve responder 201")
                .isEqualTo(201);
        String folderId = jsonField("id", folder.body());
        assertThat(folderId.length()).as("a pasta criada precisa devolver id para o upload").isGreaterThan(20);

        ApiResponse upload = postMultipart("/internal/documents", folderName + ".txt", folderId, loginToken);
        if (upload.status() != 201) {
            throw new AssertionError("upload na pasta criada devia responder 201, veio " + upload.status()
                    + "; body=" + safeText(upload.body(), loginToken)
                    + "; logs=" + safeAppLogs(loginToken));
        }
        assertThat(jsonField("id", upload.body()).length()).as("o upload precisa devolver id do documento").isGreaterThan(20);
        assertThat(jsonNumber("currentVersion", upload.body()))
                .as("o documento comeca na versao 1")
                .isEqualTo(1);
        // O accessToken do login e esperado no corpo do login; a prova de uso dele esta nos headers acima.
        assertNoSensitiveLeak(registration.body() + login.body() + folder.body() + upload.body());
    }

    @Test
    @DisplayName("BE-04 (e): sem Authorization /internal/folders devolve 401 e nao cria pasta")
    void missingAuthorizationIsRejectedWithoutCreatingFolder() {
        assertThat(composeUp().exitCode()).as("a subida do compose para o caso 401 falhou").isZero();
        assertThat(awaitHealthyActuator()).contains("\"status\":\"UP\"");

        String folderName = "unauth-" + uniqueSuffix();
        long before = folderCount(folderName);
        ApiResponse denied = postJson("/internal/folders", folderBody(folderName), null);
        assertThat(denied.status())
                .as("requisicao sem Authorization deve responder 401")
                .isEqualTo(401);
        assertThat(denied.body()).contains("Unauthorized");
        assertThat(folderCount(folderName))
                .as("a requisicao 401 nao pode criar pasta")
                .isEqualTo(before);
    }

    @Test
    @DisplayName("BE-04 (f): sufixo UUID permite dois tenants sem conflito 409")
    void uniqueSuffixKeepsTenantRegistrationConflictFree() {
        assertThat(composeUp().exitCode()).as("a subida do compose para o caso de unicidade falhou").isZero();
        assertThat(awaitHealthyActuator()).contains("\"status\":\"UP\"");

        String suffixA = uniqueSuffix();
        String suffixB = uniqueSuffix();
        ApiResponse first = postJson("/internal/registrations", registrationBody(suffixA), null);
        assertThat(first.status()).as("primeiro tenant com sufixo unico deve responder 201").isEqualTo(201);
        ApiResponse second = postJson("/internal/registrations", registrationBody(suffixB), null);
        assertThat(second.status()).as("segundo tenant com sufixo unico nao pode colidir (409)").isEqualTo(201);

        assertThat(jsonField("slug", first.body())).isNotEqualTo(jsonField("slug", second.body()));
        assertThat(jsonField("companyId", first.body())).isNotEqualTo(jsonField("companyId", second.body()));
        assertThat(jsonField("email", registrationBody(suffixA)))
                .isNotEqualTo(jsonField("email", registrationBody(suffixB)));
    }

    private record ApiResponse(int status, String body) {
    }

    private record CommandResult(int exitCode, String output) {
        private String redacted(Map<String, String> currentSecrets) {
            return redact(output, currentSecrets);
        }
    }

    private static final String MIGRATION_SQL =
            "SELECT (SELECT COUNT(*) FROM flyway_schema_history), "
                    + "(SELECT COUNT(*) FROM flyway_schema_history WHERE success = true), "
                    + "(SELECT version FROM flyway_schema_history WHERE success = true "
                    + " ORDER BY installed_rank DESC LIMIT 1);";

    private static final String SMOKE_PASSWORD = "SmokePass123!";

    private static String uniqueSuffix() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String registrationBody(String suffix) {
        return "{\"company\":{\"legalName\":\"On Prem " + suffix + " Ltda\","
                + "\"tradeName\":\"On Prem " + suffix + "\","
                + "\"document\":\"" + validCnpj(suffix) + "\","
                + "\"slug\":\"onprem-" + suffix + "\"},"
                + "\"admin\":{\"name\":\"Admin " + suffix + "\","
                + "\"email\":\"" + smokeEmail(suffix) + "\","
                + "\"password\":\"" + SMOKE_PASSWORD + "\"}}";
    }

    private static String loginBody(String suffix, String companyId) {
        return "{\"email\":\"" + smokeEmail(suffix) + "\",\"password\":\"" + SMOKE_PASSWORD + "\","
                + "\"companyId\":\"" + companyId + "\"}";
    }

    private static String folderBody(String name) {
        return "{\"name\":\"" + name + "\",\"parentId\":null}";
    }

    private static String smokeEmail(String suffix) {
        return "admin-" + suffix + "@example.test";
    }

    /** CNPJ numerico valido, derivado do sufixo para nao repetir documento entre execucoes. */
    private static String validCnpj(String suffix) {
        StringBuilder base = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            base.append(Character.digit(suffix.charAt(i), 16) % 10);
        }
        boolean allSame = base.chars().allMatch(c -> c == base.charAt(0));
        if (allSame) {
            base.setCharAt(0, base.charAt(0) == '9' ? '8' : '9');
        }
        String digits = base.toString();
        int[] weights1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] weights2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int sum1 = 0;
        int sum2 = 0;
        for (int i = 0; i < 12; i++) {
            int value = digits.charAt(i) - '0';
            sum1 += value * weights1[i];
            sum2 += value * weights2[i];
        }
        int first = sum1 % 11 < 2 ? 0 : 11 - (sum1 % 11);
        sum2 += first * weights2[12];
        int second = sum2 % 11 < 2 ? 0 : 11 - (sum2 % 11);
        return digits + first + second;
    }

    private ApiResponse postJson(String path, String body, String bearerToken) {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + httpPort + path))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (bearerToken != null) {
            request.header("Authorization", "Bearer " + bearerToken);
        }
        return send(request.build());
    }

    private ApiResponse postMultipart(String path, String fileName, String folderId, String bearerToken) {
        String boundary = "----atlasEcmSmoke" + uniqueSuffix();
        String body = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"title\"\r\n\r\n"
                + "Smoke " + fileName + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"parentFolderId\"\r\n\r\n"
                + folderId + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: text/plain\r\n\r\n"
                + "conteudo do smoke on-premise\r\n"
                + "--" + boundary + "--\r\n";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + httpPort + path))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + bearerToken)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return send(request);
    }

    private ApiResponse send(HttpRequest request) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return new ApiResponse(response.statusCode(), response.body());
        } catch (IOException e) {
            throw new AssertionError("requisicao HTTP do smoke falhou: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("requisicao HTTP do smoke interrompida", e);
        }
    }

    private static String jsonField(String name, String body) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\"([^\"]*)\"")
                .matcher(body == null ? "" : body);
        if (!matcher.find()) {
            throw new AssertionError("campo JSON ausente na resposta: " + name);
        }
        return matcher.group(1);
    }

    private static int jsonNumber(String name, String body) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*(\\d+)")
                .matcher(body == null ? "" : body);
        if (!matcher.find()) {
            throw new AssertionError("campo numerico JSON ausente na resposta: " + name);
        }
        return Integer.parseInt(matcher.group(1));
    }

    private static List<String> jsonArray(String name, String body) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\\[([^\\]]*)\\]")
                .matcher(body == null ? "" : body);
        if (!matcher.find()) {
            throw new AssertionError("array JSON ausente na resposta: " + name);
        }
        List<String> values = new ArrayList<>();
        for (String item : matcher.group(1).split(",")) {
            String value = item.trim().replace("\"", "");
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        return values;
    }

    private void assertNoSensitiveLeak(String text, String... extras) {
        String original = text == null ? "" : text;
        List<String> sensitiveValues = new ArrayList<>();
        if (secrets != null) {
            sensitiveValues.addAll(secrets.values());
        }
        sensitiveValues.add(SMOKE_PASSWORD);
        for (String extra : extras) {
            if (extra != null && !extra.isBlank()) {
                sensitiveValues.add(extra);
            }
        }
        for (String value : List.copyOf(sensitiveValues)) {
            if (value == null || value.isBlank()) {
                continue;
            }
            assertThat(original.contains(value))
                    .as("token/senha/PEM nao podem aparecer no texto original inspecionado")
                    .isFalse();
            String compact = value.replaceAll("\\s+", "");
            if (compact.length() > 32 && !compact.equals(value)) {
                assertThat(original.contains(compact))
                        .as("o valor compactado de um segredo nao pode aparecer no texto original")
                        .isFalse();
            }
        }
    }

    private String safeText(String text, String... extras) {
        String safe = redact(text, secrets);
        safe = safe.replace(SMOKE_PASSWORD, "[REDACTED]");
        for (String extra : extras) {
            if (extra != null && !extra.isBlank()) {
                safe = safe.replace(extra, "[REDACTED]");
            }
        }
        return safe;
    }

    private String safeAppLogs(String... extras) {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        CommandResult logs = composeCommand(env, 60, "logs", "--tail", "80", "app");
        return "exit=" + logs.exitCode() + "; output=" + safeText(logs.output(), extras);
    }

    private long folderCount(String name) {
        String value = psql("SELECT COUNT(*) FROM folders WHERE name = '" + name + "';").trim();
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new AssertionError("contagem de pastas invalida: " + value.replace(name, "[REDACTED]"), e);
        }
    }

    private String psql(String sql) {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        CommandResult result = composeCommand(env, 120,
                "exec", "-T", "postgres", "psql", "-U", "atlas", "-d", "atlas_ecm", "-tAc", sql);
        assertThat(result.exitCode())
                .as("consulta SQL do smoke falhou (exit=%d): %s", result.exitCode(), result.redacted(secrets))
                .isZero();
        return result.output();
    }

    private static String uniqueProjectName() {
        return "atlas-ecm-onprem-" + UUID.randomUUID();
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("nao foi possivel escolher porta livre para o smoke", e);
        }
    }

    private static Map<String, String> ephemeralSecrets() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            Base64.Encoder pemEncoder = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8));
            String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                    + pemEncoder.encodeToString(pair.getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                    + pemEncoder.encodeToString(pair.getPublic().getEncoded())
                    + "\n-----END PUBLIC KEY-----\n";
            byte[] passwordBytes = new byte[32];
            new SecureRandom().nextBytes(passwordBytes);
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(passwordBytes);
            return Map.of(
                    "POSTGRES_PASSWORD", password,
                    "JWT_PRIVATE_KEY", privatePem,
                    "JWT_PUBLIC_KEY", publicPem);
        } catch (Exception e) {
            throw new IllegalStateException("nao foi possivel gerar segredos efemeros do smoke", e);
        }
    }

    private CommandResult composeUp() {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        return composeCommand(env, 900, "up", "-d", "--build", "--wait");
    }

    private CommandResult composeDown() {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        return composeCommand(env, 180, "down", "-v");
    }

    private CommandResult composeConfig(Map<String, String> env) {
        return composeCommand(env, 60, "config", "--quiet");
    }

    private CommandResult composeCommand(Map<String, String> env, long timeoutSeconds, String... arguments) {
        List<String> command = new ArrayList<>();
        command.add("docker");
        command.add("compose");
        command.add("-f");
        command.add(composeFile().toString());
        command.add("--project-name");
        command.add(projectName);
        command.addAll(List.of(arguments));
        return runCommand(command, env, timeoutSeconds);
    }

    private CommandResult dockerCommand(long timeoutSeconds, String... arguments) {
        List<String> command = new ArrayList<>();
        command.add("docker");
        command.addAll(List.of(arguments));
        return runCommand(command, new HashMap<>(System.getenv()), timeoutSeconds);
    }

    private static CommandResult runCommand(List<String> command, Map<String, String> env, long timeoutSeconds) {
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.environment().clear();
            builder.environment().putAll(env);
            builder.redirectErrorStream(true);
            Process process = builder.start();
            StringBuilder output = new StringBuilder();
            Thread reader = new Thread(() -> {
                try (BufferedReader buffered = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = buffered.readLine()) != null) {
                        output.append(line).append('\n');
                    }
                } catch (IOException ignored) {
                    // O codigo de saida e a causa da falha; a leitura e apenas diagnostico.
                }
            }, "onprem-smoke-output");
            reader.setDaemon(true);
            reader.start();

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(10, TimeUnit.SECONDS);
            }
            reader.join(5_000);
            int exitCode = finished ? process.exitValue() : -1;
            return new CommandResult(exitCode, output.toString());
        } catch (IOException e) {
            throw new IllegalStateException("falha ao executar " + command.get(0) + " " + command.get(1), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("comando interrompido: " + command.get(0) + " " + command.get(1), e);
        }
    }

    private String awaitHealthyActuator() {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + httpPort + "/actuator/health"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        Instant deadline = Instant.now().plus(Duration.ofMinutes(5));
        String lastBody = "";
        while (Instant.now().isBefore(deadline)) {
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                lastBody = response.body().replaceAll("\\s+", "");
                if (response.statusCode() == 200 && lastBody.contains("\"status\":\"UP\"")) {
                    return lastBody;
                }
            } catch (IOException e) {
                lastBody = e.getClass().getSimpleName();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("espera do health interrompida", e);
            }
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("espera do health interrompida", e);
            }
        }
        throw new AssertionError("/actuator/health nao ficou UP em 5 min; ultima resposta=" + redact(lastBody, secrets));
    }

    private String migrationRow() {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        CommandResult result = composeCommand(env, 120,
                "exec", "-T", "postgres", "psql", "-U", "atlas", "-d", "atlas_ecm", "-tAc", MIGRATION_SQL);
        assertThat(result.exitCode())
                .as("consulta de flyway_schema_history falhou (exit=%d): %s", result.exitCode(), result.redacted(secrets))
                .isZero();
        return result.output().trim();
    }

    private void assertRuntimeLoggingPresentInContainer() {
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(secrets);
        env.put("ATLAS_HTTP_PORT", String.valueOf(httpPort));
        CommandResult result = composeCommand(env, 60,
                "exec", "-T", "app", "sh", "-c",
                "ls /app/deps | grep -E 'logback-(classic|core)'");
        assertThat(result.exitCode())
                .as("o runtime da imagem precisa conter logback em /app/deps (exit=%d): %s",
                        result.exitCode(), result.redacted(secrets))
                .isZero();
        assertThat(result.output())
                .as("o starter de logging precisa copiar os jars de logback para /app/deps")
                .contains("logback-classic-", "logback-core-");
    }

    private void assertNoResidue() {
        CommandResult volumes = dockerCommand(60, "volume", "ls",
                "--filter", "label=com.docker.compose.project=" + projectName, "--format", "{{.Name}}");
        assertThat(volumes.exitCode())
                .as("docker volume ls falhou (exit=%d): %s", volumes.exitCode(), redact(volumes.output(), secrets))
                .isZero();
        assertThat(volumes.output().trim())
                .as("down -v nao pode deixar volume do projeto %s", projectName)
                .isEmpty();

        CommandResult containers = dockerCommand(60, "ps", "-aq",
                "--filter", "label=com.docker.compose.project=" + projectName);
        assertThat(containers.exitCode())
                .as("docker ps falhou (exit=%d): %s", containers.exitCode(), redact(containers.output(), secrets))
                .isZero();
        assertThat(containers.output().trim())
                .as("down -v nao pode deixar container do projeto %s", projectName)
                .isEmpty();
    }

    private void assertNoSecretLeak(CommandResult result) {
        for (String value : secrets.values()) {
            boolean leaked = result.output().contains(value)
                    || result.output().contains(value.replaceAll("\\s+", ""));
            assertThat(leaked)
                    .as("a saida do compose nao pode conter segredo efemero")
                    .isFalse();
        }
    }

    private static String redact(String output, Map<String, String> currentSecrets) {
        String sanitized = output == null ? "" : output;
        for (String value : currentSecrets.values()) {
            sanitized = sanitized.replace(value, "[REDACTED]");
            String compact = value.replaceAll("\\s+", "");
            if (compact.length() > 32) {
                sanitized = sanitized.replace(compact, "[REDACTED]");
            }
        }
        return sanitized;
    }

    private static Path composeFile() {
        Path start = Paths.get("").toAbsolutePath().normalize();
        for (Path current = start; current != null; current = current.getParent()) {
            Path candidate = current.resolve("docker").resolve("docker-compose.onprem.yml");
            if (Files.isRegularFile(current.resolve("backend/bootstrap/pom.xml")) && Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("raiz do repositorio nao encontrada a partir de " + start);
    }
}
