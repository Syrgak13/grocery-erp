package kg.groceryerp.shared.error;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import org.springframework.stereotype.Component;

/**
 * Русские заголовки и сообщения ошибок из {@code problem-messages.properties}.
 * Шаблон сообщения может содержать именованные параметры: {@code «{name}»}.
 * Поле {@code message} нужно прямым клиентам API; интерфейс переводит по коду сам.
 */
@Component
public class ProblemMessages {

    private static final String RESOURCE = "problem-messages.properties";

    private final Properties messages = new Properties();

    public ProblemMessages() {
        try (InputStream in = ProblemMessages.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " not found on classpath");
            }
            messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String title(ErrorCode code) {
        return messages.getProperty(code.name() + ".title", code.name());
    }

    public String message(ErrorCode code, Map<String, Object> params) {
        String template = messages.getProperty(code.name() + ".message", title(code));
        String result = template;
        for (Map.Entry<String, Object> param : params.entrySet()) {
            result = result.replace("{" + param.getKey() + "}", String.valueOf(param.getValue()));
        }
        return result;
    }

    /** Есть ли текст для каждого кода — проверяется тестом. */
    public boolean hasTitle(ErrorCode code) {
        return messages.containsKey(code.name() + ".title");
    }
}
