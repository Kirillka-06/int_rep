package ru.kiryu.demo.userinterface.implementation;

import ru.kiryu.demo.memory.implementation.DBConnection;
import ru.kiryu.demo.memory.implementation.DBConnection.Config;
import ru.kiryu.demo.memory.implementation.DBConnection.DatabaseException;
import ru.kiryu.demo.memory.implementation.DBConnection.SchemaException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.Optional;

/**
 * Диалог подключения к базе данных при запуске. Работает до создания сервиса (сервису нужно уже
 * готовое хранилище), поэтому говорит с {@link DBConnection} напрямую; это единственное такое место.
 * <p>
 * Если базы нет или структура не подходит, пользователь выбирает: повторить, подключиться к другой базе,
 * создать таблицы (только если в базе нет ни одной таблицы программы) или работать в памяти.
 */
public final class DatabaseSetupDialog {

    private final BufferedReader in;
    private final PrintStream out;

    public DatabaseSetupDialog(BufferedReader in, PrintStream out) {
        this.in = in;
        this.out = out;
    }

    /**
     * @return открытое подключение или пусто, если пользователь выбрал работу в памяти
     * @throws IllegalArgumentException пользователь отменил запуск (или закрыл ввод)
     */
    public Optional<DBConnection> connect(Config initial) {
        Config config = initial;
        out.println("-- Database connection --");
        while (true) {
            out.println("Database: " + config.url() + ", user: " + config.user());
            try {
                DBConnection connection = DBConnection.open(config, false);
                out.println("Connected.");
                return Optional.of(connection);
            } catch (SchemaException e) {
                switch (e.status()) {
                    case EMPTY -> {
                        out.println("This database has no application tables.");
                        String choice = ask("  1 - create the tables here, 2 - connect to another database,"
                                + " 3 - work in memory (data will not be saved), 0 - exit", "1230");
                        if (choice.equals("1")) {
                            try {
                                DBConnection connection = DBConnection.open(config, true);
                                out.println("Tables created. Connected.");
                                return Optional.of(connection);
                            } catch (DatabaseException failure) {
                                out.println("Could not create the tables: " + failure.getMessage());
                                continue;
                            }
                        }
                        Optional<Config> next = chooseOther(choice, config);
                        if (next.isPresent()) {
                            config = next.get();
                        } else if (choice.equals("3")) {
                            return Optional.empty();
                        }
                    }
                    default -> {
                        out.println(e.getMessage() + ".");
                        out.println("The tables cannot be created over existing ones: that could damage the data.");
                        String choice = ask("  2 - connect to another database, 3 - work in memory"
                                + " (data will not be saved), 0 - exit", "230");
                        Optional<Config> next = chooseOther(choice, config);
                        if (next.isPresent()) {
                            config = next.get();
                        } else if (choice.equals("3")) {
                            return Optional.empty();
                        }
                    }
                }
            } catch (DatabaseException e) {
                out.println("Could not connect: " + e.getMessage());
                String choice = ask("  1 - retry, 2 - enter other connection settings,"
                        + " 3 - work in memory (data will not be saved), 0 - exit", "1230");
                if (choice.equals("2")) {
                    config = askConfig(config);
                } else if (choice.equals("3")) {
                    return Optional.empty();
                } else if (choice.equals("0")) {
                    throw cancelled();
                }
            }
        }
    }

    /** Обрабатывает "2" (другая база) и "0" (выйти); для остальных вариантов возвращает пусто. */
    private Optional<Config> chooseOther(String choice, Config current) {
        if (choice.equals("0")) {
            throw cancelled();
        }
        return choice.equals("2") ? Optional.of(askConfig(current)) : Optional.empty();
    }

    private Config askConfig(Config current) {
        String url = readLine("URL (Enter - keep " + current.url() + "): ");
        String user = readLine("User (Enter - keep " + current.user() + "): ");
        String password = readPassword("Password (Enter - empty; input is hidden if the console allows): ");
        return new Config(url.isEmpty() ? current.url() : url, user.isEmpty() ? current.user() : user, password);
    }

    private String ask(String options, String allowed) {
        while (true) {
            out.println(options);
            String answer = readLine("> ");
            if (answer.length() == 1 && allowed.contains(answer)) {
                return answer;
            }
            out.println("Choose one of the options.");
        }
    }

    private String readLine(String prompt) {
        out.print(prompt);
        out.flush();
        try {
            String line = in.readLine();
            if (line == null) {
                throw cancelled();
            }
            return line.strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Пароль без эха, если у программы есть настоящая консоль; иначе обычное чтение строки. */
    private String readPassword(String prompt) {
        java.io.Console console = System.console();
        if (console != null) {
            char[] password = console.readPassword("%s", prompt);
            return password == null ? "" : new String(password);
        }
        return readLine(prompt);
    }

    private static IllegalArgumentException cancelled() {
        return new IllegalArgumentException("Startup cancelled (no database connection chosen)");
    }
}
