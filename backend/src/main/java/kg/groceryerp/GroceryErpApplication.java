package kg.groceryerp;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Точка входа модульного монолита Grocery ERP (ADR-0001).
 * Модули лежат в пакетах {@code kg.groceryerp.<module>}; общий код — в {@code shared}.
 */
@SpringBootApplication
public class GroceryErpApplication {

    /** Операторские команды (API.md §5.13) выполняются без веб-сервера и завершают процесс. */
    static final String OPERATOR_PREFIX = "--operator.";

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(GroceryErpApplication.class);
        boolean operatorCommand = Arrays.stream(args).anyMatch(arg -> arg.startsWith(OPERATOR_PREFIX));
        if (operatorCommand) {
            application.setWebApplicationType(WebApplicationType.NONE);
            System.exit(SpringApplication.exit(application.run(args)));
        }
        application.run(args);
    }
}
