package pl.koder95.incydentariusz.web;

import com.samskivert.mustache.Mustache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Kompilator Mustache: wartość {@code null} renderuje się jako pusty tekst, a puste napisy i zero
 * są w sekcjach fałszem. Brakujący klucz nadal kończy się błędem, więc literówki w szablonach
 * wychodzą w testach.
 */
@Configuration(proxyBeanMethods = false)
class MustacheConfiguration {

  @Bean
  Mustache.Compiler mustacheCompiler(Mustache.TemplateLoader mustacheTemplateLoader) {
    return Mustache.compiler()
        .withLoader(mustacheTemplateLoader)
        .nullValue("")
        .emptyStringIsFalse(true)
        .zeroIsFalse(true);
  }
}
