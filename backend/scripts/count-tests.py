#!/usr/bin/env python3
"""Contagem oficial de testes do reactor Atlas ECM.

Por que este script existe (GAP-4, REVIEW-L1-022-CONFIRMATION §7)
--------------------------------------------------------------
O Surefire/Failsafe escreve dois relatórios por classe: `TEST-<FQN>.xml` e
`<FQN>.txt`. Para uma classe JUnit 5 que usa `@Nested`, o `.txt` da classe
externa reporta **`Tests run: 0`** mesmo com todos os testes verdes e o XML
correto. Motivo upstream: [SUREFIRE-3356] - containers `@Nested` compartilham
o `sourceName` da classe externa, e o Surefire abria/fechava um test set para
cada um deles, zerando as estatísticas do `.txt` externo. Corrigido pelo
PR apache/maven-surefire#3454, mesclado em 2026-09-14, **ainda sem release**
(nasceu depois do 3.6.0, de 2026-08-31). Verificado por bytecode: 3.6.0 nao
possui `isSurefireTestSetContainer`.

Consequência prática: **`AclPerformanceIT` tem 16 testes e o `.txt` diz 0** — e
o mesmo acontece com mais 4 classes com `@Nested` na suíte de unidade
(`AclManageGuardTest` 15, `AclResolutionSnapshotServiceTest` 19,
`PermissionApplicationServiceImplTest` 41, `FolderOwnerMappingTest` 8). O total
subnotificado por `.txt` é de **99 testes**. Qualquer gate que conte por
`grep "Tests run" *.txt` erra, e já erramos a contagem três vezes nesta sessão.

O que este script faz
--------------------
1. Enumera **todos** os `*-reports` de surefire e failsafe (o módulo `bootstrap`
   roda os dois, e os dois contam para o total).
2. Conta por **XML**, que é a fonte confiável.
3. Compara com o `.txt` de cada classe e **falha** se alguma divergir sem causa
   explicada. A lista de `@Nested` é lida do **código**, não mantida à mão: uma
   classe nova que declara `@Nested` entra sozinha, e o gate continua valendo.
4. Sai com código 1 se houver qualquer falha, erro, skip ou divergência não
   explicada.

Uso (a partir de `backend/`, com a suíte já rodada):

    python3 scripts/count-tests.py
    python3 scripts/count-tests.py --quiet     # só o total

Não é um substituto do build: ele lê o que o build deixou. Se `TOTAL` for 0, a
suíte não rodou.

[SUREFIRE-3356]: https://github.com/apache/maven-surefire/issues/3356
"""

import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

QUIET = "--quiet" in sys.argv


def classes_with_nested():
    """FQN das classes de teste que declaram `@Nested`.

    A lista é derivada do código, não mantida à mão: uma classe nova com `@Nested`
    entra sozinha na lista de divergência esperada, e o gate continua valendo sem
    ninguém precisar lembrar de atualizar nada. Os relatórios XML não servem para
    isto - o Surefire grava o `classname` de tudo sob o nome da classe externa,
    então o XML não distingue um `@Nested` de um método direto.
    """
    found = set()
    for path in glob.glob("**/src/test/java/**/*Test.java", recursive=True) + \
            glob.glob("**/src/test/java/**/*IT.java", recursive=True):
        source = open(path, encoding="utf-8", errors="replace").read()
        if "@Nested" not in source:
            continue
        package = re.search(r"^package\s+([\w.]+)\s*;", source, re.M)
        class_name = re.search(r"^(?:public\s+|final\s+|abstract\s+)*class\s+(\w+)", source, re.M)
        if package and class_name:
            found.add(f"{package.group(1)}.{class_name.group(1)}")
    return found


def report_dirs():
    dirs = glob.glob("**/target/surefire-reports", recursive=True)
    dirs += glob.glob("**/target/failsafe-reports", recursive=True)
    return sorted(set(dirs))


def read_xml(path):
    root = ET.parse(path).getroot()
    return (
        int(root.get("tests", 0)),
        int(root.get("failures", 0)),
        int(root.get("errors", 0)),
        int(root.get("skipped", 0)),
    )


def read_txt(path):
    match = re.search(r"Tests run: (\d+)", open(path, encoding="utf-8", errors="replace").read())
    return int(match.group(1)) if match else None


def main():
    total = failures = errors = skipped = 0
    divergences = []
    printed = 0
    nested_classes = classes_with_nested()

    for directory in report_dirs():
        for xml in sorted(glob.glob(os.path.join(directory, "TEST-*.xml"))):
            t, f, e, s = read_xml(xml)
            total += t
            failures += f
            errors += e
            skipped += s
            if t:
                printed += 1

            if not QUIET:
                module = directory.split("/target/")[0]
                print(f"{module:34} {directory.split('/target/')[1][:22]:24} "
                      f"{t:>6} {f:>4} {e:>4} {s:>4}")

            simple = os.path.basename(xml)[len("TEST-"):-len(".xml")]
            # O .txt correspondente NAO leva o prefixo "TEST-": e `<FQN>.txt`.
            txt = os.path.join(directory, simple + ".txt")
            if os.path.exists(txt):
                reported = read_txt(txt)
                if reported is not None and reported != t:
                    divergences.append((simple, t, reported, simple in nested_classes))

    if total == 0:
        print("\nNENHUM relatório encontrado: a suíte não rodou.", file=sys.stderr)
        return 1

    if divergences:
        print("\nDivergência .txt vs .xml (o .txt NÃO é fonte confiável):", file=sys.stderr)
        for name, xml_count, txt_count, is_nested in divergences:
            if is_nested:
                print(f"  [SUREFIRE-3356, @Nested] {name.split('.')[-1]}: "
                      f"txt={txt_count} xml={xml_count} (conta por XML)", file=sys.stderr)
            else:
                print(f"  [NÃO CONHECIDA] {name}: txt={txt_count} xml={xml_count} — "
                      f"investigar antes de confiar em qualquer contagem", file=sys.stderr)
        unknown = [d for d in divergences if not d[3]]
        if unknown:
            print(f"\n{len(unknown)} divergência(s) desconhecida(s).", file=sys.stderr)
            return 1

    if not QUIET:
        print(f"\nclasses com testes: {printed}")
    print(f"TOTAL testes = {total} | falhas = {failures} | erros = {errors} | skips = {skipped}")
    return 0 if (failures == 0 and errors == 0 and skipped == 0) else 1


if __name__ == "__main__":
    sys.exit(main())
