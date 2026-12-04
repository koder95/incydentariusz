package pl.koder95.incydentariusz;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Granice modułów: logika ({@code pl.koder95:incydentariusz}) nie zna warstwy web ani startera, a
 * web nie zna startera.
 */
@AnalyzeClasses(
    packages = "pl.koder95.incydentariusz",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundariesTest {

  @ArchTest
  static final ArchRule logicDoesNotDependOnWeb =
      noClasses()
          .that()
          .resideInAPackage("pl.koder95.incydentariusz..")
          .and()
          .resideOutsideOfPackage("pl.koder95.incydentariusz.web..")
          .and()
          .doNotHaveSimpleName("IncydentariuszApplication")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "pl.koder95.incydentariusz.web..",
              "org.springframework.web..",
              "org.springframework.security.web..",
              "com.samskivert.mustache..");

  @ArchTest
  static final ArchRule nothingDependsOnStarter =
      noClasses()
          .that()
          .doNotHaveSimpleName("IncydentariuszApplication")
          .should()
          .dependOnClassesThat()
          .haveSimpleName("IncydentariuszApplication");
}
