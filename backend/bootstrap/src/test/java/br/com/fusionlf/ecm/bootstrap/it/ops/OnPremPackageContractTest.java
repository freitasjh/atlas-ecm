package br.com.fusionlf.ecm.bootstrap.it.ops;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static package contract (BE-01/BE-02/BE-03/BE-05, casos (a), (b), (i) e guardas de logging). Runs in Surefire: no Spring,
 * no Testcontainers and no Docker daemon are needed to read the files.
 */
class OnPremPackageContractTest {

    @Test
    @DisplayName("BE-01 (a): Dockerfile multi-stage, API-only e compatível com JAR thin")
    void dockerfileIsMultiStageApiOnly() throws IOException {
        Path dockerfile = repositoryRoot().resolve("docker").resolve("Dockerfile");
        assertThat(Files.isRegularFile(dockerfile))
                .as("docker/Dockerfile deve existir na raiz do repositório")
                .isTrue();

        String raw = Files.readString(dockerfile, StandardCharsets.UTF_8);
        String text = String.join("\n", raw.lines().map(String::trim).toList());
        String lower = text.toLowerCase(Locale.ROOT);

        int builderAt = text.indexOf("FROM maven:3.9-eclipse-temurin-21 AS builder");
        int runtimeAt = text.indexOf("FROM eclipse-temurin:21-jre");
        assertThat(builderAt)
                .as("builder deve ser maven:3.9-eclipse-temurin-21 com estágio nomeado")
                .isGreaterThanOrEqualTo(0);
        assertThat(runtimeAt)
                .as("runtime deve ser eclipse-temurin:21-jre")
                .isGreaterThanOrEqualTo(0);
        assertThat(builderAt)
                .as("o estágio builder deve vir antes do runtime")
                .isLessThan(runtimeAt);

        int backendWorkdirAt = text.indexOf("WORKDIR /build/backend");
        int firstRunAt = text.indexOf("RUN mvn -B -DskipTests clean install");
        assertThat(backendWorkdirAt)
                .as("o Maven deve executar na raiz do reactor, que é backend/")
                .isBetween(builderAt, firstRunAt);

        assertThat(text)
                .as("o builder deve compilar o reactor sem testes")
                .contains("RUN mvn -B -DskipTests clean install");
        assertThat(text)
                .as("o builder deve copiar as dependências de runtime do bootstrap")
                .contains("mvn -B -pl bootstrap dependency:copy-dependencies")
                .contains("-DincludeScope=runtime")
                .contains("-DoutputDirectory=/build/deps");
        assertThat(countOccurrences(text, "-DskipTests"))
                .as("-DskipTests só pode existir no builder da imagem")
                .isEqualTo(1);
        assertThat(text.indexOf("-DskipTests"))
                .as("-DskipTests deve estar entre o builder e o runtime")
                .isBetween(builderAt, runtimeAt);

        assertThat(text)
                .as("o runtime deve copiar o JAR thin do bootstrap")
                .contains("/build/backend/bootstrap/target/atlas-ecm-bootstrap-*.jar")
                .contains("/app/app.jar");
        assertThat(text)
                .as("o runtime deve copiar as dependências para /app/deps")
                .contains("/build/deps")
                .contains("/app/deps");
        assertThat(text)
                .as("o runtime deve usar classpath explícito, não manifest de fat JAR")
                .contains("/app/app.jar:/app/deps/*")
                .contains("br.com.fusionlf.ecm.AtlasEcmApplication");

        assertThat(text)
                .as("a API deve expor a porta 8080")
                .contains("EXPOSE 8080");
        assertThat(text)
                .as("o storage precisa ser um volume persistente")
                .contains("VOLUME /var/lib/atlas/storage");

        List<String> userDirectives = text.lines()
                .filter(line -> line.matches("(?i)USER\\s+.*"))
                .toList();
        assertThat(userDirectives)
                .as("o runtime precisa declarar explicitamente um usuário não-root")
                .hasSize(1);
        String userSpec = userDirectives.get(0).replaceFirst("(?i)^USER\\s+", "");
        assertThat(userSpec)
                .as("USER não pode ser root")
                .isNotEmpty()
                .doesNotContain("root")
                .doesNotMatch("0(:\\d+)?");

        List<String> forbidden = List.of(
                "java -jar", "nginx", "frontend", "onlyoffice", "licen", "8070",
                "spring-boot-maven-plugin");
        assertThat(forbidden.stream().filter(lower::contains).toList())
                .as("o pacote é API-only e não assume fat JAR nem componentes fora de escopo")
                .isEmpty();

        assertThat(text.lines()
                .filter(line -> line.startsWith("ENV "))
                .filter(line -> line.matches("(?i).*(PASSWORD|SECRET|TOKEN|PRIVATE_KEY|PUBLIC_KEY|JWT_.*KEY).*"))
                .toList())
                .as("nenhuma credencial pode ser declarada como ENV no Dockerfile")
                .isEmpty();
        assertThat(lower)
                .as("nenhum PEM ou variável de segredo pode ser embutido no Dockerfile")
                .doesNotContain("-----begin")
                .doesNotContain("postgres_password=")
                .doesNotContain("jwt_private_key=")
                .doesNotContain("jwt_public_key=");
    }

    @Test
    @DisplayName("BE-02 (b): compose com 2 serviços saudáveis, volumes named e segredos obrigatórios")
    void composeHasTwoHealthyServicesAndNoHardcodedSecrets() throws IOException {
        Path composeFile = repositoryRoot().resolve("docker").resolve("docker-compose.onprem.yml");
        assertThat(Files.isRegularFile(composeFile))
                .as("docker/docker-compose.onprem.yml deve existir na raiz do repositório")
                .isTrue();

        String raw = Files.readString(composeFile, StandardCharsets.UTF_8);
        List<String> lines = raw.lines().toList();
        List<String> trimmed = lines.stream()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .toList();
        String lower = raw.toLowerCase(Locale.ROOT);

        List<String> services = childBlock(lines, "services", 0);
        assertThat(keysAtIndent(services, 2))
                .as("o compose deve conter exatamente os serviços app e postgres")
                .containsExactlyInAnyOrder("app", "postgres");

        List<String> app = childBlock(services, "app", 2);
        List<String> postgres = childBlock(services, "postgres", 2);
        assertThat(app).as("o serviço app precisa existir").isNotEmpty();
        assertThat(postgres).as("o serviço postgres precisa existir").isNotEmpty();
        String appText = flatten(app);
        String postgresText = flatten(postgres);

        assertThat(postgresText)
                .as("o banco deve usar postgres:16 e volume nomeado")
                .contains("image: postgres:16")
                .contains("- postgres-data:/var/lib/postgresql/data");
        assertThat(keysAtIndent(childBlock(lines, "volumes", 0), 2))
                .as("os volumes de banco e storage precisam ser nomeados no topo do compose")
                .contains("postgres-data", "atlas-storage");

        assertThat(flatten(childBlock(postgres, "healthcheck", 4)))
                .as("o healthcheck do banco deve usar pg_isready")
                .contains("CMD-SHELL")
                .contains("pg_isready");
        assertThat(flatten(childBlock(app, "healthcheck", 4)))
                .as("o healthcheck da app deve consultar o actuator no container")
                .contains("CMD-SHELL")
                .contains("/actuator/health");
        assertThat(flatten(childBlock(app, "depends_on", 4)))
                .as("a app só pode iniciar depois que o banco estiver healthy")
                .contains("postgres:")
                .contains("condition: service_healthy");

        assertThat(flatten(childBlock(app, "build", 4)))
                .as("o build deve apontar para o Dockerfile de BE-01 na raiz do contexto")
                .contains("context: ..")
                .contains("dockerfile: docker/Dockerfile");
        assertThat(flatten(app))
                .as("datasource, JWT e storage devem vir de env; nenhum segredo pode ter default")
                .contains("SPRING_DATASOURCE_URL: \"jdbc:postgresql://postgres:5432/${POSTGRES_DB:-atlas_ecm}\"")
                .contains("SPRING_DATASOURCE_USERNAME: \"${POSTGRES_USER:-atlas}\"")
                .contains("SPRING_DATASOURCE_PASSWORD: \"${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is required}\"")
                .contains("JWT_PRIVATE_KEY: \"${JWT_PRIVATE_KEY:?JWT_PRIVATE_KEY is required}\"")
                .contains("JWT_PUBLIC_KEY: \"${JWT_PUBLIC_KEY:?JWT_PUBLIC_KEY is required}\"")
                .contains("ATLAS_STORAGE_PATH: /var/lib/atlas/storage")
                .contains("- atlas-storage:/var/lib/atlas/storage");
        assertThat(postgresText)
                .as("nome de banco/usuário podem ter default; senha não pode")
                .contains("POSTGRES_DB: \"${POSTGRES_DB:-atlas_ecm}\"")
                .contains("POSTGRES_USER: \"${POSTGRES_USER:-atlas}\"")
                .contains("POSTGRES_PASSWORD: \"${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is required}\"");
        assertThat(trimmed(app))
                .as("a porta HTTP deve ser configurável sem fixar 8080 no host")
                .contains("- \"${ATLAS_HTTP_PORT:-8080}:8080\"");

        assertThat(trimmed.stream()
                .filter(line -> line.toLowerCase(Locale.ROOT).contains("container_name"))
                .toList())
                .as("container_name fixo causaria colisão entre projetos")
                .isEmpty();
        assertThat(trimmed.stream()
                .filter(line -> line.matches("(?i)name:\\s*[^\\s#].*"))
                .toList())
                .as("o compose não pode fixar project name")
                .isEmpty();
        assertThat(trimmed.stream()
                .filter(line -> line.toUpperCase(Locale.ROOT).contains("COMPOSE_PROJECT_NAME"))
                .toList())
                .as("o chamador deve definir o projeto; o compose não pode fixá-lo")
                .isEmpty();
        assertThat(trimmed.stream()
                .filter(line -> line.matches("(?i)(POSTGRES_PASSWORD|SPRING_DATASOURCE_PASSWORD|JWT_PRIVATE_KEY|JWT_PUBLIC_KEY)\\s*:.*"))
                .filter(line -> !line.contains("${") || !line.contains(":?"))
                .toList())
                .as("todas as variáveis secretas devem usar interpolated required (:?)")
                .isEmpty();
        assertThat(lower)
                .as("nenhum PEM pode ser embutido no compose")
                .doesNotContain("-----begin");
    }

    @Test
    @DisplayName("BE-02: .dockerignore higieniza o contexto sem remover insumos do build")
    void dockerignoreKeepsBuildContextLean() throws IOException {
        Path ignoreFile = repositoryRoot().resolve(".dockerignore");
        assertThat(Files.isRegularFile(ignoreFile))
                .as(".dockerignore deve existir na raiz do repositório")
                .isTrue();

        List<String> patterns = Files.readAllLines(ignoreFile, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isBlank() && !line.startsWith("#"))
                .toList();

        assertThat(patterns)
                .as("o contexto não pode carregar git, build outputs, specs nem logs locais")
                .contains(".git", "**/target", "frontend/node_modules", "frontend/dist",
                        ".spec", ".agents", ".codex", "*.log");
        assertThat(patterns)
                .as("segredos locais e arquivos de ambiente não podem entrar no contexto de build")
                .contains(".env", "*.pem", "*.key", ".aws");
        assertThat(patterns)
                .as("um curinga global descartaria backend/, docker/, POMs e mvnw necessários ao build")
                .doesNotContain("*", "**", "**/*", "backend", "backend/", "docker", "docker/",
                        "pom.xml", "**/pom.xml", "mvnw", "**/mvnw");
    }

    @Test
    @DisplayName("BE-03: bootstrap declara spring-boot-starter-logging com escopo runtime")
    void bootstrapPomDeclaresLoggingRuntime() throws IOException {
        Path pom = repositoryRoot().resolve("backend").resolve("bootstrap").resolve("pom.xml");
        assertThat(Files.isRegularFile(pom))
                .as("backend/bootstrap/pom.xml deve existir na raiz do repositório")
                .isTrue();

        String xml = Files.readString(pom, StandardCharsets.UTF_8);
        List<String> loggingDependencies = dependencyBlocks(xml, "spring-boot-starter-logging");

        assertThat(loggingDependencies)
                .as("o bootstrap precisa declarar explicitamente spring-boot-starter-logging")
                .hasSize(1);
        String dependency = loggingDependencies.get(0);
        assertThat(dependency)
                .as("a dependência precisa ser do grupo org.springframework.boot")
                .contains("<groupId>org.springframework.boot</groupId>");
        assertThat(dependency.replaceAll("\\s+", ""))
                .as("o starter de logging precisa estar no escopo runtime para entrar em /app/deps")
                .contains("<scope>runtime</scope>");
    }

    @Test
    @DisplayName("BE-03: bootstrap declara spring-boot-starter-tomcat com escopo runtime")
    void bootstrapPomDeclaresTomcatRuntime() throws IOException {
        Path pom = repositoryRoot().resolve("backend").resolve("bootstrap").resolve("pom.xml");
        String xml = Files.readString(pom, StandardCharsets.UTF_8);
        List<String> tomcatDependencies = dependencyBlocks(xml, "spring-boot-starter-tomcat");

        assertThat(tomcatDependencies)
                .as("o bootstrap precisa declarar explicitamente spring-boot-starter-tomcat no runtime")
                .hasSize(1);
        assertThat(tomcatDependencies.get(0).replaceAll("\\s+", ""))
                .as("o servlet container precisa estar no escopo runtime para abrir a porta 8080")
                .contains("<scope>runtime</scope>");
    }

    @Test
    @DisplayName("BE-05 (i): runbook air-gap, copiável e sem segredos reais")
    void runbookIsLiteralAndAirGapReady() throws IOException {
        Path runbook = repositoryRoot().resolve("docs").resolve("onprem.md");
        assertThat(Files.isRegularFile(runbook))
                .as("docs/onprem.md deve existir na raiz do repositório")
                .isTrue();

        String raw = Files.readString(runbook, StandardCharsets.UTF_8);
        String lower = raw.toLowerCase(Locale.ROOT);

        assertThat(raw)
                .as("o pacote documentado é API-only")
                .contains("API-only");
        for (String image : List.of(
                "maven:3.9-eclipse-temurin-21", "eclipse-temurin:21-jre", "postgres:16")) {
            assertThat(raw)
                    .as("o runbook air-gap precisa listar a imagem %s", image)
                    .contains(image);
        }
        assertThat(lower)
                .as("air-gap exige salvar e carregar as imagens antes do up")
                .contains("docker save")
                .contains("docker load");
        assertThat(lower)
                .as("os pré-requisitos de Docker e Compose precisam ser explícitos")
                .contains("docker 24+")
                .contains("compose v2");

        assertThat(raw)
                .as("o runbook precisa usar o compose real do pacote")
                .contains("docker/docker-compose.onprem.yml");
        assertThat(raw)
                .as("os comandos de subida e descida precisam ser literais")
                .contains("docker compose --project-name")
                .contains("up -d --build --wait")
                .contains("down -v");
        assertThat(raw)
                .as("o aviso de perda de dados do down -v é obrigatório")
                .contains("down -v")
                .contains("perda de dados");
        assertThat(lower)
                .as("a verificação humana na bancada precisa ser identificada como HITL")
                .contains("hitl");

        for (String variable : List.of(
                "POSTGRES_PASSWORD", "JWT_PRIVATE_KEY", "JWT_PUBLIC_KEY", "ATLAS_HTTP_PORT")) {
            assertThat(raw)
                    .as("o runbook precisa nomear a variável %s", variable)
                    .contains(variable);
        }
        List<String> secretAssignments = raw.lines()
                .map(String::trim)
                .filter(line -> line.matches("(?i)(POSTGRES_PASSWORD|JWT_PRIVATE_KEY|JWT_PUBLIC_KEY)\\s*=.*"))
                .toList();
        assertThat(secretAssignments)
                .as("o exemplo de ambiente precisa definir as três variáveis secretas")
                .hasSizeGreaterThanOrEqualTo(3);
        for (String assignment : secretAssignments) {
            assertThat(assignment)
                    .as("todo segredo do exemplo precisa ser placeholder, nunca valor real: %s", assignment.split("=", 2)[0])
                    .matches("(?i)(POSTGRES_PASSWORD|JWT_PRIVATE_KEY|JWT_PUBLIC_KEY)\\s*=<[^>]+>");
        }
        assertThat(secretAssignments.stream()
                .map(line -> line.split("=", 2)[0].trim().toUpperCase(Locale.ROOT))
                .toList())
                .as("as três variáveis secretas obrigatórias precisam estar presentes")
                .contains("POSTGRES_PASSWORD", "JWT_PRIVATE_KEY", "JWT_PUBLIC_KEY");
        assertThat(raw)
                .as("nenhum PEM real pode ser embutido no runbook")
                .doesNotContain("-----BEGIN");

        assertThat(raw)
                .as("o health deve ser verificado antes de qualquer chamada de domínio")
                .contains("GET /actuator/health")
                .contains("\"status\":\"UP\"");
        assertThat(raw)
                .as("as 41 migrations e a versão terminal precisam ser verificadas no banco")
                .contains("flyway_schema_history")
                .contains("20261216001")
                .contains("41|41|20261216001");

        assertThat(raw)
                .as("o registro e o login precisam ser verificados com seus status e papel")
                .contains("POST /internal/registrations")
                .contains("COMPANY_ADMIN")
                .contains("POST /internal/auth/login")
                .contains("companyId");
        assertThat(raw)
                .as("pasta e upload precisam ser verificados na ordem correta")
                .contains("POST /internal/folders")
                .contains("POST /internal/documents")
                .contains("parentFolderId")
                .contains("currentVersion")
                .doesNotContain("currentVersionNumber");
        assertThat(raw)
                .as("o critério de tempo do runbook precisa ser explícito")
                .contains("≤ 30 min");
    }

    private static List<String> dependencyBlocks(String xml, String artifactId) {
        Matcher blocks = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL).matcher(xml);
        List<String> matches = new ArrayList<>();
        String artifact = "<artifactId>" + artifactId + "</artifactId>";
        while (blocks.find()) {
            if (blocks.group(1).contains(artifact)) {
                matches.add(blocks.group(1));
            }
        }
        return matches;
    }

    private static List<String> childBlock(List<String> lines, String header, int headerIndent) {
        String prefix = " ".repeat(headerIndent) + header + ":";
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).equals(prefix)) {
                start = i + 1;
                break;
            }
        }
        if (start < 0) {
            return List.of();
        }
        List<String> block = new ArrayList<>();
        for (int i = start; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                block.add(line);
                continue;
            }
            int indent = line.length() - line.stripLeading().length();
            if (indent <= headerIndent) {
                break;
            }
            block.add(line);
        }
        return block;
    }

    private static List<String> keysAtIndent(List<String> block, int indent) {
        String regex = "^ {" + indent + "}[A-Za-z0-9_.-]+:\\s*(#.*)?$";
        return block.stream()
                .filter(line -> line.matches(regex))
                .map(line -> line.strip().replaceFirst(":.*$", ""))
                .toList();
    }

    private static List<String> trimmed(List<String> block) {
        return block.stream().map(String::trim).toList();
    }

    private static String flatten(List<String> block) {
        return String.join("\n", trimmed(block));
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int from = 0;
        while ((from = text.indexOf(needle, from)) >= 0) {
            count++;
            from += needle.length();
        }
        return count;
    }

    private static Path repositoryRoot() {
        Path start = Paths.get("").toAbsolutePath().normalize();
        for (Path current = start; current != null; current = current.getParent()) {
            if (Files.isRegularFile(current.resolve("backend/bootstrap/pom.xml"))
                    && Files.isDirectory(current.resolve("docker"))) {
                return current;
            }
        }
        throw new IllegalStateException("raiz do repositório não encontrada a partir de " + start);
    }
}
