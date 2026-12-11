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
import ru.kiryu.demo.userinterface.implementation.GraphicalUserInterface;

import java.nio.file.Path;

/**
 * Собирает программу: выбирает реализации, создаёт объекты и связывает их через конструкторы.
 * Это единственное место, где вызываются конструкторы реализаций.
 * <p>
 * Параметры командной строки (все необязательные):
 * {@code --storage memory|json|file|db}, {@code --path <путь или адрес>}, {@code --ui cli|gui}.
 */
public class App implements AutoCloseable {

    private final MemoryConnection memory;
    private final UserInterface ui;

    public App(String[] args) {
        Options options = Options.parse(args);
        this.memory = createMemory(options.storage(), options.path());
        try {
            RepetitionModel model = createModel(memory.getSetting("model").orElse(SM2.NAME));
            StudyService service = new StudyService(memory, model, new TimeProvider());
            this.ui = createUserInterface(options.ui(), service);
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

    private static MemoryConnection createMemory(String type, String path) {
        return switch (type) {
            case "memory" -> new InMemoryConnection();
            case "json" -> new JsonConnection(Path.of(path));
            case "file" -> new FileStructureConnection(Path.of(path));
            case "db" -> new DBConnection(path);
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

    private static UserInterface createUserInterface(String type, StudyService service) {
        return switch (type) {
            case "cli" -> new CommandLineInterface(service);
            case "gui" -> new GraphicalUserInterface(service);
            default -> throw new IllegalArgumentException("Неизвестный интерфейс: " + type + " (доступно: cli, gui)");
        };
    }

    // ================= параметры запуска

    private record Options(String storage, String path, String ui) {

        static Options parse(String[] args) {
            String storage = "memory";
            String path = "data";
            String ui = "cli";
            for (int i = 0; i < args.length; i += 2) {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("У параметра " + args[i] + " нет значения");
                }
                switch (args[i]) {
                    case "--storage" -> storage = args[i + 1];
                    case "--path" -> path = args[i + 1];
                    case "--ui" -> ui = args[i + 1];
                    default -> throw new IllegalArgumentException("Неизвестный параметр: " + args[i]);
                }
            }
            return new Options(storage, path, ui);
        }
    }
}
