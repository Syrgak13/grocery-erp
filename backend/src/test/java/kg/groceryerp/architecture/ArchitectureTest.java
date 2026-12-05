package kg.groceryerp.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.web.bind.annotation.RestController;

/**
 * Границы модульного монолита (ADR-0001, ARCHITECTURE §4.3) и правила кода из CLAUDE.md.
 * Правила действуют уже сейчас, чтобы каждый следующий спринт им подчинялся.
 */
@AnalyzeClasses(packages = "kg.groceryerp", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = "kg.groceryerp.";
    private static final Set<String> TIME_TYPES = Set.of(
            LocalDate.class.getName(), LocalDateTime.class.getName(), LocalTime.class.getName(),
            Instant.class.getName(), ZonedDateTime.class.getName(), OffsetDateTime.class.getName());
    private static final Set<String> FLOATING_TYPES = Set.of(
            "double", "float", Double.class.getName(), Float.class.getName());

    /** Модуль может использовать другой модуль только через его пакет {@code api}; {@code shared} — общий. */
    @ArchTest
    static final ArchRule modulesTalkOnlyThroughApi = classes()
            .that().resideInAPackage("kg.groceryerp..")
            .should(accessOtherModulesOnlyThroughApi())
            .allowEmptyShould(true);

    /** {@code shared} — основание графа и не зависит от бизнес-модулей. */
    @ArchTest
    static final ArchRule sharedDoesNotDependOnModules = classes()
            .that().resideInAPackage("kg.groceryerp.shared..")
            .should(dependOnlyOnSharedOrExternal());

    @ArchTest
    static final ArchRule modulesAreFreeOfCycles = slices()
            .matching("kg.groceryerp.(*)..")
            .should().beFreeOfCycles()
            .allowEmptyShould(true);

    /** CLAUDE.md, правило 9: «сегодня» и «сейчас» — только через BusinessClock. */
    @ArchTest
    static final ArchRule noSystemTimeOutsideBusinessClock = noClasses()
            .that().resideOutsideOfPackage("kg.groceryerp.shared.time..")
            .should().callMethodWhere(callsNowWithoutClock())
            .because("business time must come from BusinessClock (Asia/Bishkek), CLAUDE.md rule 9");

    /** CLAUDE.md, правило 1: никаких double/float в деньгах, количествах, домене и API. */
    @ArchTest
    static final ArchRule noFloatingPointInDomainWebAndMoney = classes()
            .that().resideInAnyPackage("..domain..", "..web..", "kg.groceryerp.shared.money..")
            .should(notUseFloatingPointTypes())
            .allowEmptyShould(true);

    /**
     * AC-REPL-09, BR-178: пополнение — только совет. Ни в пополнении, ни в заказах нет фоновых задач,
     * которые могли бы создать заказ поставщику.
     */
    @ArchTest
    static final ArchRule noScheduledJobsCreateOrders = com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods()
            .that().areDeclaredInClassesThat().resideInAnyPackage("kg.groceryerp.replenishment..",
                    "kg.groceryerp.purchases..")
            .should().beAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")
            .because("AC-REPL-09: recommendations are advice only, no background job creates purchase orders");

    @ArchTest
    static final ArchRule webDoesNotUsePersistence = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..persistence..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainDoesNotDependOnWeb = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..web..", "org.springframework.web..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controllersLiveInWebPackages = classes()
            .that().areAnnotatedWith(RestController.class)
            .should().resideInAPackage("..web..")
            .allowEmptyShould(true);

    private static Optional<String> moduleOf(JavaClass javaClass) {
        String name = javaClass.getPackageName();
        if (!name.startsWith(ROOT)) {
            return Optional.empty();
        }
        String rest = name.substring(ROOT.length());
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    private static ArchCondition<JavaClass> accessOtherModulesOnlyThroughApi() {
        return new ArchCondition<>("access other modules only through their api package") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                Optional<String> originModule = moduleOf(origin);
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    Optional<String> targetModule = moduleOf(target);
                    if (originModule.isEmpty() || targetModule.isEmpty()
                            || targetModule.equals(originModule) || targetModule.get().equals("shared")) {
                        continue;
                    }
                    boolean throughApi = target.getPackageName().startsWith(ROOT + targetModule.get() + ".api");
                    if (!throughApi) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static ArchCondition<JavaClass> dependOnlyOnSharedOrExternal() {
        return new ArchCondition<>("depend only on shared or external classes") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    Optional<String> targetModule = moduleOf(dependency.getTargetClass());
                    if (targetModule.isPresent() && !targetModule.get().equals("shared")) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static DescribedPredicate<JavaMethodCall> callsNowWithoutClock() {
        return new DescribedPredicate<>("now() without an explicit Clock") {
            @Override
            public boolean test(JavaMethodCall call) {
                return call.getName().equals("now")
                        && TIME_TYPES.contains(call.getTargetOwner().getName())
                        && call.getTarget().getRawParameterTypes().isEmpty();
            }
        };
    }

    private static ArchCondition<JavaClass> notUseFloatingPointTypes() {
        return new ArchCondition<>("not use double or float") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                javaClass.getFields().forEach(field -> report(events, field.getRawType(), field.getFullName()));
                javaClass.getMethods().forEach(method -> {
                    report(events, method.getRawReturnType(), method.getFullName());
                    method.getRawParameterTypes().forEach(type -> report(events, type, method.getFullName()));
                });
                javaClass.getConstructors().forEach(constructor -> constructor.getRawParameterTypes()
                        .forEach(type -> report(events, type, constructor.getFullName())));
            }

            private void report(ConditionEvents events, JavaClass type, String where) {
                if (FLOATING_TYPES.contains(type.getName())) {
                    events.add(SimpleConditionEvent.violated(type, where + " uses " + type.getName()));
                }
            }
        };
    }


    /**
     * springdoc называет схему по простому имени класса: два DTO с одним именем (например, вложенные
     * {@code Line}) тихо сливаются в одну схему и ломают типы клиента. Повторяющиеся имена — только с {@code @Schema(name)}.
     */
    @ArchTest
    static final ArchRule webDtoSchemaNamesAreUnique = classes()
            .that().resideInAPackage("..web..").and().areRecords()
            .should(new ArchCondition<JavaClass>("have a unique OpenAPI schema name") {
                private final java.util.Map<String, String> seen = new java.util.HashMap<>();

                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    String name = item.tryGetAnnotationOfType(io.swagger.v3.oas.annotations.media.Schema.class)
                            .map(io.swagger.v3.oas.annotations.media.Schema::name)
                            .filter(value -> !value.isEmpty())
                            .orElse(item.getSimpleName());
                    String other = seen.putIfAbsent(name, item.getName());
                    if (other != null && !other.equals(item.getName())) {
                        events.add(SimpleConditionEvent.violated(item,
                                "Schema name " + name + " is used by " + other + " and " + item.getName()));
                    }
                }
            });
}
