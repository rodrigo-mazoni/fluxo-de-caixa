package br.com.fluxocaixa.consolidado.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;

/** Dois beans com o mesmo nome impedem o serviço de subir. Aqui isso aparece sem precisar de Docker. */
class NomesDeBeansTest {

    @Test
    void naoHaDoisBeansComOMesmoNome() {
        var beans = new DefaultListableBeanFactory();
        beans.setAllowBeanDefinitionOverriding(false);
        new ClassPathBeanDefinitionScanner(beans).scan(
                "br.com.fluxocaixa.consolidado.application", "br.com.fluxocaixa.consolidado.infrastructure");

        assertThatCode(() -> new ConfigurationClassPostProcessor().postProcessBeanDefinitionRegistry(beans))
                .doesNotThrowAnyException();
    }
}
