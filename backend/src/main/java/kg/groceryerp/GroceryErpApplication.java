package kg.groceryerp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Точка входа модульного монолита Grocery ERP (ADR-0001).
 * Модули лежат в пакетах {@code kg.groceryerp.<module>}; общий код — в {@code shared}.
 */
@SpringBootApplication
public class GroceryErpApplication {

    public static void main(String[] args) {
        SpringApplication.run(GroceryErpApplication.class, args);
    }
}
