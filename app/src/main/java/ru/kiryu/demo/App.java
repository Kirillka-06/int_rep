package ru.kiryu.demo;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.memory.implementation.DBConnection;
import ru.kiryu.demo.memory.implementation.FileStructureConnection;
import ru.kiryu.demo.memory.implementation.InMemoryConnection;
import ru.kiryu.demo.memory.implementation.JsonConnection;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;
import ru.kiryu.demo.repetitionmodel.implementation.FSRS;
import ru.kiryu.demo.repetitionmodel.implementation.SM2;
import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.time.TimeProvider;
import ru.kiryu.demo.userinterface.UserInterface;
import ru.kiryu.demo.userinterface.implementation.CommandLineInterface;
import ru.kiryu.demo.userinterface.implementation.ConsoleEncoding;
import ru.kiryu.demo.userinterface.implementation.DatabaseSetupDialog;
import ru.kiryu.demo.userinterface.implementation.GraphicalUserInterface;
import ru.kiryu.demo.userinterface.implementation.web.WebInterface;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.file.Path;

/**
 * Собирает программу: выбирает реализации, создаёт объекты и связывает их через конструкторы.
 * Это единственное место, где вызываются конструкторы реализаций.
 * <p>
 * Параметры командной строки (все необязательные):
 * {@code --storage memory|json|file|db}, {@code --path <путь или адрес>}, {@code --ui cli|gui|web}, {@code --port 8080} (для web).
 * <p>
 * Для {@code --storage db} адрес и учётные данные берутся из переменных окружения
 * ({@code DB_URL} или {@code DB_HOST}, {@code DB_PORT}, {@code DB_NAME}; {@code DB_USER}, {@code DB_PASSWORD});
 * {@code --path} может заменить адрес. Пароль в параметры командной строки не передаётся намеренно.
 */
public class App implements AutoCloseable {

    private final MemoryConnection memory;
    private final UserInterface ui;

    public App(String[] args) {
        Options options = Options.parse(args);
        // Один ввод и один вывод на всю программу: диалог подключения и интерфейс читают тот же поток
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, ConsoleEncoding.input()));
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, ConsoleEncoding.output());
        this.memory = createMemory(options.storage(), options.path(), in, out);
        try {
            RepetitionModel model = createModel(memory.getSetting("model").orElse(SM2.NAME));
            StudyService service = new StudyService(memory, model, new TimeProvider());
            this.ui = createUserInterface(options, service, in, out);
        } catch (RuntimeException e) {
            memory.close();
            throw e;
        }
    }

    /** Запускает интерфейс; возвращается, когда пользователь вышел. */
    public void run() {
        ui.run();
    }

    @Override
    public void close() {
        memory.close();
    }

    // ================= выбор реализаций

    private static MemoryConnection createMemory(String type, String path, BufferedReader in, PrintStream out) {
        return switch (type) {
            case "memory" -> new InMemoryConnection();
            case "json" -> new JsonConnection(Path.of(path == null ? "data" : path));
            case "file" -> new FileStructureConnection(Path.of(path == null ? "data" : path));
            case "db" -> new DatabaseSetupDialog(in, out)
                    .connect(DBConnection.Config.fromEnvironment(path))
                    .<MemoryConnection>map(connection -> connection)
                    .orElseGet(() -> {
                        out.println("Работаем в памяти: данные пропадут при выходе.");
                        return new InMemoryConnection();
                    });
            default -> throw new IllegalArgumentException(
                    "Неизвестное хранилище: " + type + " (доступно: memory, json, file, db)");
        };
    }

    private static RepetitionModel createModel(String name) {
        return switch (name) {
            case SM2.NAME -> new SM2();
            case FSRS.NAME -> new FSRS();
            default -> throw new IllegalArgumentException("Неизвестная модель повторения: " + name);
        };
    }

    private static UserInterface createUserInterface(Options options, StudyService service,
                                                     BufferedReader in, PrintStream out) {
        return switch (options.ui()) {
            case "cli" -> new CommandLineInterface(service, in, out);
            case "gui" -> new GraphicalUserInterface(service);
            case "web" -> new WebInterface(service, options.port(), out);
            default -> throw new IllegalArgumentException(
                    "Неизвестный интерфейс: " + options.ui() + " (доступно: cli, gui, web)");
        };
    }

    // ================= параметры запуска

    private record Options(String storage, String path, String ui, int port) {

        static Options parse(String[] args) {
            String storage = "memory";
            String path = null;
            String ui = "cli";
            int port = 8080;
            for (int i = 0; i < args.length; i += 2) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("У параметра " + args[i] + " нет значения");
                }
                switch (args[i]) {
                    case "--storage" -> storage = args[i + 1];
                    case "--path" -> path = args[i + 1];
                    case "--ui" -> ui = args[i + 1];
                    case "--port" -> port = parsePort(args[i + 1]);
                    default -> throw new IllegalArgumentException("Неизвестный параметр: " + args[i]);
                }
            }
            return new Options(storage, path, ui, port);
        }

        private static int parsePort(String text) {
            try {
                int port = Integer.parseInt(text);
                if (port >= 1 && port <= 65535) {
                    return port;
                }
            } catch (NumberFormatException ignored) {
                // сообщение ниже
            }
            throw new IllegalArgumentException("Порт должен быть числом от 1 до 65535: " + text);
        }
    }
}
