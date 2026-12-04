package kg.groceryerp.users.application;

import java.io.PrintStream;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Выполняет операторскую команду и завершает процесс. Включается только аргументом
 * {@code --operator.reset-owner-password=<login>}; в этом режиме веб-сервер не запускается
 * ({@code GroceryErpApplication}), поэтому команду можно выполнить рядом с работающим backend.
 * Пароль печатается в stdout один раз и в журнал приложения не пишется (SECURITY §8.3).
 */
@Component
@ConditionalOnProperty(OperatorCommandRunner.RESET_OWNER_PASSWORD)
class OperatorCommandRunner implements ApplicationRunner {

    static final String RESET_OWNER_PASSWORD = "operator.reset-owner-password";

    private final OperatorPasswordReset reset;
    private final PrintStream out;

    OperatorCommandRunner(OperatorPasswordReset reset) {
        this.reset = reset;
        this.out = System.out;
    }

    @Override
    public void run(ApplicationArguments args) {
        String login = args.getOptionValues(RESET_OWNER_PASSWORD).getFirst();
        String temporary = reset.resetOwnerPassword(login);
        out.println("Временный пароль владельца " + login + ": " + temporary);
        out.println("Передайте его владельцу. При входе система попросит сменить пароль. Все сеансы завершены.");
    }
}
