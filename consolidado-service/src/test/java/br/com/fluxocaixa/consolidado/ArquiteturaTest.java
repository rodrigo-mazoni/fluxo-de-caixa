package br.com.fluxocaixa.consolidado;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Transforma as regras de dependência da documentação em regras que quebram o build. */
class ArquiteturaTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("br.com.fluxocaixa.consolidado");

    @Test
    void dominioSoDependeDoJava() {
        classes().that().resideInAPackage("..domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..domain..")
                .check(CLASSES);
    }

    @Test
    void aplicacaoNaoConheceInfraestrutura() {
        noClasses().that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "java.sql..",
                        "org.springframework.jdbc..", "org.springframework.web..", "org.springframework.kafka..")
                .check(CLASSES);
    }

    @Test
    void entradaHttpNaoAcessaOBancoDireto() {
        noClasses().that().resideInAPackage("..web..")
                .should().dependOnClassesThat().resideInAnyPackage("..persistence..", "org.springframework.jdbc..")
                .check(CLASSES);
    }

    @Test
    void entradaHttpEMensageriaNaoSeConhecem() {
        noClasses().that().resideInAPackage("..web..")
                .should().dependOnClassesThat().resideInAPackage("..messaging..").check(CLASSES);
        noClasses().that().resideInAPackage("..messaging..")
                .should().dependOnClassesThat().resideInAPackage("..web..").check(CLASSES);
    }

    /** Quem usa um adaptador recebe a interface da aplicação, nunca a classe concreta. */
    @Test
    void soAPersistenciaConheceAsClassesDePersistencia() {
        noClasses().that().resideOutsideOfPackage("..persistence..")
                .should().dependOnClassesThat().resideInAPackage("..persistence..").check(CLASSES);
    }
}
