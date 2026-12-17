package ru.kiryu.demo.userinterface.implementation;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Выбор кодировки для консоли. Консоль Windows работает в своей кодовой странице (например, Cp866),
 * а не в UTF-8, поэтому читать и писать нужно в ней, иначе кириллица превращается в «?».
 * <p>
 * Порядок выбора:
 * <ol>
 *   <li>явное указание: {@code -Dapp.encoding=Cp866} или переменная окружения {@code APP_ENCODING};</li>
 *   <li>кодировка консоли, которую сообщает JVM ({@code stdin.encoding}, {@code stdout.encoding});</li>
 *   <li>{@code native.encoding}, затем кодировка по умолчанию.</li>
 * </ol>
 * Если получилась чистая ASCII (так бывает при ненастроенной локали), берётся UTF-8.
 */
public final class ConsoleEncoding {

    private ConsoleEncoding() {
    }

    public static Charset input() {
        return resolve("stdin.encoding", "stdout.encoding", "sun.stdout.encoding");
    }

    public static Charset output() {
        return resolve("stdout.encoding", "sun.stdout.encoding");
    }

    private static Charset resolve(String... consoleProperties) {
        Charset chosen = fromName(System.getProperty("app.encoding"));
        if (chosen == null) {
            chosen = fromName(System.getenv("APP_ENCODING"));
        }
        for (int i = 0; chosen == null && i < consoleProperties.length; i++) {
            chosen = fromName(System.getProperty(consoleProperties[i]));
        }
        if (chosen == null) {
            chosen = fromName(System.getProperty("native.encoding"));
        }
        if (chosen == null) {
            chosen = Charset.defaultCharset();
        }
        return chosen.equals(StandardCharsets.US_ASCII) ? StandardCharsets.UTF_8 : chosen;
    }

    private static Charset fromName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return Charset.forName(name.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
