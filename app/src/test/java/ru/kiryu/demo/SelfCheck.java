package ru.kiryu.demo;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.memory.implementation.DBConnection;
import ru.kiryu.demo.memory.implementation.InMemoryConnection;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.entity.state.CardReviewState;
import ru.kiryu.demo.entity.state.FSRSState;
import ru.kiryu.demo.entity.state.SM2State;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;
import ru.kiryu.demo.repetitionmodel.implementation.SM2;
import ru.kiryu.demo.service.SearchResult;
import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.time.TimeProvider;
import ru.kiryu.demo.userinterface.implementation.CommandLineInterface;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Простая самопроверка без внешних библиотек: java -cp out:testout ru.kiryu.demo.SelfCheck */
public class SelfCheck {

    private static int failures = 0;
    private static int checks = 0;

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 9, 10, 0);

    public static void main(String[] args) {
        testSm2();
        testMemoryContract(new InMemoryConnection(), "Memory");
        testDatabase();
        testService();
        testCliScenario();
        testCliErrorsAndEof();
        testSearch();
        testCliSearch();
        testCliSearchActions();
        testCliFindInTree();
        testCliSearchEscape();
        testMoving();
        testCliMoving();
        testEditing();
        testCliEditDelete();
        System.out.println();
        System.out.println(checks + " проверок, ошибок: " + failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    // ================= SM2

    private static void testSm2() {
        System.out.println("-- SM2");
        SM2 sm2 = new SM2();
        SM2State s0 = (SM2State) sm2.initialState(T0);
        check(s0.due().equals(T0) && s0.easeFactor() == 2.5 && s0.repetitions() == 0, "начальное состояние");

        SM2State s1 = (SM2State) sm2.review(s0, Rating.GOOD, T0);
        check(s1.intervalDays() == 1 && s1.due().equals(T0.plusDays(1)) && s1.repetitions() == 1, "GOOD №1: 1 день");
        SM2State s2 = (SM2State) sm2.review(s1, Rating.GOOD, T0.plusDays(1));
        check(s2.intervalDays() == 6 && s2.due().equals(T0.plusDays(7)), "GOOD №2: 6 дней");
        SM2State s3 = (SM2State) sm2.review(s2, Rating.GOOD, T0.plusDays(7));
        check(s3.intervalDays() == 15 && s3.easeFactor() == 2.5, "GOOD №3: 6 * 2.5 = 15 дней, EF не меняется");

        SM2State again = (SM2State) sm2.review(s3, Rating.AGAIN, T0.plusDays(22));
        check(again.repetitions() == 0 && again.intervalDays() == 1
                && again.due().equals(T0.plusDays(22).plusMinutes(10)) && again.easeFactor() == 2.3, "AGAIN: сброс, 10 минут, EF 2.3");
        check(((SM2State) sm2.review(s0, Rating.EASY, T0)).easeFactor() == 2.6, "EASY: EF 2.6");
        check(((SM2State) sm2.review(s0, Rating.HARD, T0)).easeFactor() == 2.36, "HARD: EF 2.36");

        SM2State low = new SM2State(T0, null, 1.3, 0, 0);
        check(((SM2State) sm2.review(low, Rating.AGAIN, T0)).easeFactor() == 1.3, "EF не опускается ниже 1.3");

        CardReviewState converted = sm2.convert(new FSRSState(T0.plusDays(3), T0, 20.0, 5.0, 1), T0);
        check(converted instanceof SM2State c && c.intervalDays() == 20 && c.due().equals(T0.plusDays(3)),
                "convert из FSRS сохраняет due и берёт интервал из стабильности");
        check(sm2.convert(s3, T0) == s3, "convert своего состояния возвращает его же");
    }

    // ================= контракт хранилища

    /** Один контракт для всех реализаций хранилища: на входе пустое хранилище. */
    private static void testMemoryContract(MemoryConnection memory, String label) {
        System.out.println("-- " + label);
        SM2State state = new SM2State(T0, null, 2.5, 0, 0);

        Folder root = memory.rootFolder();
        check(root.isRoot(), "корень существует и у него нет родителя");

        Folder langs = memory.save(Folder.draft("Языки", root));
        Module english = memory.save(Module.draft("Английский", langs));
        Card apple = memory.save(Card.draft("apple", "Тема", "яблоко").withModuleId(english.id()).withState(state));
        check(langs.id() > 0 && english.id() > 0 && apple.id() > 0, "id присваиваются");
        check(memory.findCard(apple.id()).isPresent() && memory.findCard(999).isEmpty(), "findCard / Optional");
        check(memory.findCards(english).size() == 1, "findCards по модулю");

        throwsIae(() -> memory.save(Card.draft("x", "Тема", "y").withModuleId(english.id())), "карта без состояния");
        throwsIae(() -> memory.save(Card.draft("x", "Тема", "y").withState(state)), "карта без модуля");
        throwsIae(() -> memory.save(Card.draft("x", "Тема", "y").withModuleId(777).withState(state)), "карта в несуществующий модуль");
        throwsIae(() -> memory.save(Card.draft("APPLE", "Тема", "z").withModuleId(english.id()).withState(state)), "дубль названия карты (без учёта регистра)");
        throwsIae(() -> memory.save(Module.draft("английский", langs)), "дубль модуля");
        throwsIae(() -> memory.save(Folder.draft("Английский", langs)), "папка с именем существующего модуля");
        throwsIae(() -> memory.save(new Folder(0, null, "Без родителя")), "папка без родителя");
        throwsIae(() -> memory.save(langs.withParentId(langs.id())), "папка внутри самой себя");
        Folder deep = memory.save(Folder.draft("Глубже", langs));
        throwsIae(() -> memory.save(langs.withParentId(deep.id())), "перенос папки в своего потомка");
        throwsIae(() -> memory.delete(root), "удаление корня");

        Card renamed = memory.save(apple.withState(new SM2State(T0.plusDays(1), T0, 2.5, 1, 1)));
        check(renamed.id() == apple.id() && memory.findAllCards().size() == 1, "save существующей карты обновляет, а не дублирует");

        memory.save(Card.draft("pear", "Тема", "груша").withModuleId(english.id())
                .withState(new SM2State(T0.minusDays(1), null, 2.5, 0, 0)));
        var due = memory.findDueCards(T0);
        check(due.size() == 1 && due.get(0).name().equals("pear"), "findDueCards: только просроченные");
        check(memory.findDueCards(T0.plusDays(2)).size() == 2
                && memory.findDueCards(T0.plusDays(2)).get(0).name().equals("pear"), "findDueCards: сортировка по due");
        check(memory.findCardsByName("PEAR").size() == 1 && memory.findModulesByName("английский", langs).size() == 1
                && memory.findFoldersByName("языки").size() == 1, "поиск по названию без учёта регистра");

        memory.setSetting("model", "SM2");
        check(memory.getSetting("model").orElse("").equals("SM2") && memory.getSetting("нет").isEmpty(), "настройки");

        memory.delete(langs);
        check(memory.findAllCards().isEmpty() && memory.findModule(english.id()).isEmpty()
                && memory.findFolder(deep.id()).isEmpty() && memory.findFolder(langs.id()).isEmpty(), "каскадное удаление папки");
        check(memory.findSubfolders(root).isEmpty(), "корень остался пустым");
    }

    // ================= PostgreSQL (только если задана TEST_DB_URL)

    /**
     * Запускается, когда задана переменная TEST_DB_URL (и при необходимости TEST_DB_USER, TEST_DB_PASSWORD).
     * База ОЧИЩАЕТСЯ (drop schema public), поэтому в адресе обязательно должно быть слово test.
     */
    private static void testDatabase() {
        String url = System.getenv("TEST_DB_URL");
        if (url == null || url.isBlank()) {
            System.out.println("-- PostgreSQL: пропущено (не задана TEST_DB_URL)");
            return;
        }
        if (!url.toLowerCase().contains("test")) {
            check(false, "TEST_DB_URL должен указывать на тестовую базу (в адресе слово test): базу очищают");
            return;
        }
        String user = System.getenv("TEST_DB_USER") == null ? "postgres" : System.getenv("TEST_DB_USER");
        String password = System.getenv("TEST_DB_PASSWORD") == null ? "" : System.getenv("TEST_DB_PASSWORD");
        DBConnection.Config config = new DBConnection.Config(url, user, password);

        resetSchema(config);
        try {
            DBConnection.open(config, false).close();
            check(false, "пустая база: ожидалось SchemaException EMPTY");
        } catch (DBConnection.SchemaException e) {
            check(e.status() == DBConnection.SchemaStatus.EMPTY, "пустая база: статус EMPTY");
        }
        try (DBConnection db = DBConnection.open(config, true)) {
            testMemoryContract(db, "PostgreSQL: контракт хранилища");
        }

        resetSchema(config);
        try (DBConnection db = DBConnection.open(config, true)) {
            StudyService service = new StudyService(db, new SM2(), fixedTime());
            Folder langs = service.createFolder("Языки", service.rootFolder());
            Module english = service.createModule("Английский", langs);
            Card apple = service.answer(service.createCard("apple", "Тема", "яблоко", english), Rating.GOOD);
            service.moveFolder(langs, service.createFolder("Архив", service.rootFolder()));
            check(service.pathOf(english).equals("/Архив/Языки/Английский"), "PostgreSQL: перемещение папки меняет пути вложенного");
            check(service.search("ЯБЛОК").size() == 1 && service.search("языки").size() == 1,
                    "PostgreSQL: поиск без учёта регистра по кириллице");
            service.switchModel(new SM2());
            db.setSetting("model", "SM2");
            check(db.findCard(apple.id()).orElseThrow().state().equals(apple.state()), "PostgreSQL: состояние SM2 читается так, как записано");
            db.saveAll(java.util.List.of(apple.withState(new FSRSState(T0, null, 1.5, 5.0, 0))));
            check(db.findCard(apple.id()).orElseThrow().state() instanceof FSRSState, "PostgreSQL: смена типа состояния переносит строку между таблицами");
        }
        try (DBConnection db = DBConnection.open(config, false)) {
            check(db.getSetting("model").orElse("").equals("SM2") && db.findAllCards().size() == 1,
                    "PostgreSQL: данные сохранились после переподключения");
        }

        executeRaw(config, "DROP TABLE cards CASCADE");
        try {
            DBConnection.open(config, true).close();
            check(false, "неполная структура: ожидалось SchemaException INCOMPATIBLE");
        } catch (DBConnection.SchemaException e) {
            check(e.status() == DBConnection.SchemaStatus.INCOMPATIBLE, "неполная структура: статус INCOMPATIBLE, поверх не создаётся");
        }
    }

    private static void resetSchema(DBConnection.Config config) {
        executeRaw(config, "DROP SCHEMA public CASCADE; CREATE SCHEMA public");
    }

    private static void executeRaw(DBConnection.Config config, String sql) {
        try (Connection connection = DriverManager.getConnection(config.url(), config.user(), config.password());
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("SQL не выполнен: " + e.getMessage(), e);
        }
    }

    // ================= сервис

    private static TimeProvider fixedTime() {
        return new TimeProvider(Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC));
    }

    private static void testService() {
        System.out.println("-- Service");
        InMemoryConnection memory = new InMemoryConnection();
        TimeProvider time = fixedTime();
        StudyService service = new StudyService(memory, new SM2(), time);

        Module module = service.createModule("Английский", service.rootFolder());
        check(service.pathOf(module).equals("/Английский") && service.pathOf(service.rootFolder()).equals("/"), "пути");
        Folder folder = service.createFolder("Языки", service.rootFolder());
        Module nested = service.createModule("Японский", folder);
        check(service.pathOf(nested).equals("/Языки/Японский"), "вложенный путь");

        check(service.nextDue().isEmpty() && !service.hasDue(), "без карт нечего повторять");
        Card card = service.createCard("apple", "Тема", "яблоко", module);
        check(card.state() != null && service.hasDue() && service.dueCards().size() == 1, "новая карта сразу готова к повторению");
        check(service.dueCards(module).size() == 1 && service.dueCards(nested).isEmpty(), "очередь по модулю");

        Card answered = service.answer(card, Rating.GOOD);
        check(answered.state().due().equals(T0.plusDays(1)) && !service.hasDue(), "после GOOD карта уходит из очереди");
        check(service.nextDue().orElseThrow().equals(T0.plusDays(1)), "nextDue");
        check(service.upcoming(7).size() == 1 && !service.upcoming(7).get(0).alreadyDue()
                && service.upcoming(7).get(0).modulePath().equals("/Английский"), "расписание");
        check(service.upcoming(0).isEmpty(), "за период, не достигающий даты, расписание пустое");

        service.setNow(T0.plusDays(3));
        check(service.now().equals(T0.plusDays(3)) && service.hasDue(), "смена времени");
        check(service.overdue(answered).equals(Duration.ofDays(2)), "опоздание считается от due");
        check(service.upcoming(1).get(0).alreadyDue(), "просроченная карта помечена в расписании");

        StudyService restarted = new StudyService(memory, new SM2(), fixedTime());
        check(restarted.now().equals(T0.plusDays(3)), "смещение времени восстанавливается из настроек");
        restarted.resetTime();
        check(restarted.now().equals(T0), "сброс времени");

        // переключение модели: фальшивая модель переводит всё в интервал 99
        RepetitionModel fake = new RepetitionModel() {
            public String name() { return "FAKE"; }
            public CardReviewState initialState(LocalDateTime now) { return new SM2State(now, null, 2.5, 0, 0); }
            public CardReviewState review(CardReviewState c, Rating r, LocalDateTime now) { return c; }
            public CardReviewState convert(CardReviewState from, LocalDateTime now) {
                return new SM2State(from.due(), from.lastReview(), 2.0, 99, 5);
            }
        };
        restarted.switchModel(fake);
        SM2State after = (SM2State) memory.findAllCards().get(0).state();
        check(after.intervalDays() == 99 && after.due().equals(answered.state().due()), "switchModel переводит состояния и сохраняет due");
        check(memory.getSetting("model").orElse("").equals("FAKE") && restarted.modelName().equals("FAKE"), "switchModel записывает название модели");
    }

    // ================= сценарий через меню

    private static String runCli(String script, TimeProvider time, StudyService[] holder) {
        InMemoryConnection memory = new InMemoryConnection();
        StudyService service = new StudyService(memory, new SM2(), time);
        if (holder != null) {
            holder[0] = service;
        }
        return runCliWith(service, script);
    }

    private static String runCliWith(StudyService service, String script) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        new CommandLineInterface(service, new BufferedReader(new StringReader(script)), out).run();
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static void testCliScenario() {
        System.out.println("-- CLI: сценарий");
        String script = String.join("\n",
                "3", ".", "Языки",                    // папка «Языки» в корне
                "2", "1", ".", "Японский",            // модуль «Японский» внутри «Языки»
                "2", ".", "Английский",               // модуль «Английский» в корне
                "1", "apple", "фрукт", "яблоко", "2", "", // карта в «Английский» (папка 1, модуль 2)
                "н",                                  // отказ начинать повторение сразу
                "7", "1", "", "3",                    // повторение всех карт: ответ, оценка GOOD
                "4", "",                              // расписание на 7 дней
                "5", "+2d",                           // сдвиг времени на 2 дня
                "д", "", "4",                         // повторение по предложению, оценка EASY
                "6", "2", "1", "0", "0", "0",        // просмотр: модуль «Английский», страница карты, назад, наверх, выход
                "0");
        StudyService[] holder = new StudyService[1];
        String output = runCli(script + "\n", fixedTime(), holder);

        has(output, "Папка создана: /Языки", "создание папки");
        has(output, "Модуль создан: /Языки/Японский", "создание модуля в папке");
        has(output, "Модуль создан: /Английский", "создание модуля в корне");
        has(output, "Карта 'apple' создана в /Английский.", "создание карты");
        has(output, "Подошло время повторения: карт в очереди - 1", "прерывание: время подошло");
        has(output, "Хорошо. Карты остаются в очереди", "отказ от повторения");
        has(output, "Следующее повторение: 2026-12-10 10:00 (через 1 д)", "результат GOOD");
        has(output, "Расписание на 7 дн.", "расписание");
        has(output, "2026-12-10 (1):", "расписание сгруппировано по дням");
        has(output, "Время программы: 2026-12-11 10:00", "смена времени");
        has(output, "Вы опоздали: самая давняя карта ждёт уже 1 д", "сообщение об опоздании");
        has(output, "Следующее повторение: 2026-12-17 10:00 (через 6 д)", "результат EASY (6 дней)");
        has(output, "яблоко", "просмотр материалов");
        has(output, "До встречи!", "выход");
        check(!output.contains("Ошибка"), "в сценарии нет ошибок");

        Module english = holder[0].modules(holder[0].rootFolder()).get(0);
        SM2State state = (SM2State) holder[0].cards(english).get(0).state();
        check(state.repetitions() == 2 && state.intervalDays() == 6 && state.easeFactor() == 2.6, "итоговое состояние карты в хранилище");
    }

    private static void testCliErrorsAndEof() {
        System.out.println("-- CLI: ошибки и конец ввода");
        String output = runCli(String.join("\n",
                "2", ".", "Дубль",
                "2", ".", "дубль",                   // повтор имени: ошибка, но программа живёт
                "5", "не дата",                       // неверная дата: ошибка
                "7",                                  // повторение без карт
                "9",                                  // неизвестная команда
                "4", "0"                              // расписание: неверное число дней
        ) + "\n", fixedTime(), null);
        has(output, "Ошибка: Папка или модуль 'дубль' уже существует", "дубль имени не роняет программу");
        has(output, "Ошибка: Не удалось разобрать дату и время", "неверная дата");
        has(output, "Карт пока нет", "повторение без карт");
        has(output, "Неизвестная команда: 9", "неизвестная команда");
        has(output, "Ошибка: Нужно целое число дней", "неверное число дней");
        has(output, "Ввод закрыт, выход.", "конец ввода завершает программу");
    }


    // ================= поиск

    /** Сервис с одинаковыми названиями в разных местах. */
    private static StudyService serviceWithDuplicates() {
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Folder root = service.rootFolder();
        Folder langs = service.createFolder("Языки", root);
        Folder prog = service.createFolder("Программирование", root);
        service.createFolder("Основы языка", prog);
        Module langBasics = service.createModule("Основы", langs);
        Module progBasics = service.createModule("Основы", prog);
        service.createCard("Что такое класс?", "Тема", "Шаблон объекта", progBasics);
        service.createCard("Что такое класс?", "Тема", "Группа студентов", langBasics);
        service.createCard("Other", "Тема", "ответ про КЛАСС", langBasics);
        return service;
    }

    private static void testSearch() {
        System.out.println("-- Search");
        StudyService service = serviceWithDuplicates();

        var basics = service.search("основы");
        check(basics.size() == 3 && basics.get(0).entity() instanceof Folder
                && basics.get(0).path().equals("/Программирование/Основы языка"), "папки идут первыми");
        check(basics.get(1).path().equals("/Программирование/Основы")
                && basics.get(2).path().equals("/Языки/Основы")
                && basics.get(1).name().equals(basics.get(2).name()), "одинаковые названия различаются путём");

        var classes = service.search("КЛАСС");
        check(classes.size() == 3 && classes.stream().allMatch(r -> r.entity() instanceof Card),
                "регистр не важен, карта находится и по названию, и по содержимому");
        check(classes.get(0).path().equals("/Программирование/Основы")
                && classes.get(1).path().equals("/Языки/Основы") && classes.get(1).name().equals("Other")
                && classes.get(2).name().equals("Что такое класс?"), "порядок карт: по пути, затем по названию");

        Folder prog = service.subfolders(service.rootFolder()).get(0);
        Module progModule = service.modules(prog).get(0);
        check(service.search("основы", prog).size() == 2, "поиск внутри папки: подпапка и модуль, без чужих");
        check(service.search("класс", progModule).size() == 1, "поиск внутри модуля");
        check(service.search("основы", progModule).isEmpty(), "сам модуль в результаты поиска внутри него не входит");
        service.createCard("Z", "Уникальная тема", "b", progModule);
        check(service.search("уникальная").size() == 1, "карта находится и по теме");
        check(service.search("корень").isEmpty(), "корневая папка не ищется");
        check(service.search("такого нет").isEmpty(), "пустой результат");
        throwsIae(() -> service.search("   "), "пустой запрос");
    }

    private static void testCliSearch() {
        System.out.println("-- CLI: поиск");
        String script = String.join("\n",
                "н",                                   // отказ от повторения, чтобы не отвлекало
                "8", "класс", "3", "0", "0", "q",      // карта №3: страница, назад к модулю, наверх, q - в меню
                "8", "основы", "1", "q",               // папка №1: открывается её уровень в дереве, q - в меню
                "8", "zzz", "q",                       // ничего не найдено, затем q на запросе
                "0");
        String output = runCliWith(serviceWithDuplicates(), script + "\n");

        has(output, "Найдено: 3", "список результатов");
        has(output, "[карта]  Что такое класс?  [/Программирование/Основы]", "карта из первого модуля");
        has(output, "[карта]  Что такое класс?  [/Языки/Основы]", "та же карта из другого модуля");
        has(output, "d N - удалить, 0 - новый поиск, q - в меню", "панель действий под результатами");
        has(output, "e N - изменить название, m N - переместить", "в панели есть изменение и перемещение");
        has(output, "Карта: Что такое класс?", "открыта страница карты");
        has(output, "Группа студентов", "показано содержание именно выбранной карты");
        has(output, "Тема: Тема", "показана тема");
        has(output, "0 - вернуться к модулю", "на странице карты выход к модулю");
        has(output, "Модуль /Языки/Основы, карт: 2", "после страницы карты - дерево на уровне модуля");
        has(output, "Папка: /Языки", "0 из модуля ведёт на уровень выше, а не в поиск");
        has(output, "[папка]  /Программирование/Основы языка", "папка в результатах");
        has(output, "[модуль] /Языки/Основы", "модуль в результатах");
        has(output, "[папка] Основы языка", "по номеру папки открыт её уровень (родительская папка)");
        has(output, "Ничего не найдено.", "сообщение о пустом результате");
        has(output, "До встречи!", "выход после поиска");
        check(!output.contains("Ошибка"), "в сценарии поиска нет ошибок");
        check(output.split("Что искать\\?", -1).length - 1 == 4, "запрос текста показан 4 раза (класс, основы, zzz, q)");
    }

    private static void testCliFindInTree() {
        System.out.println("-- CLI: поиск в дереве просмотра");
        String script = String.join("\n", "н",
                "6", "f класс", "0",                   // поиск от корня, 0 - назад к дереву
                "f класс", "3", "0", "0", "0", "q",    // снова, перейти к карте №3, страница, назад, наверх, q - в меню
                "6", "2", "1", "f класс", "0", "q",    // внутри модуля Языки/Основы: 2 результата
                "6", "2", "find основы", "q",          // внутри папки Языки: найдётся её модуль
                "0");
        String output = runCliWith(serviceWithDuplicates(), script + "\n");
        has(output, "Найдено: 3", "поиск от корня находит всё");
        has(output, "0 - назад к дереву", "в панели результатов выход к дереву");
        has(output, "Группа студентов", "переход из результатов к странице карты");
        has(output, "Найдено: 2", "поиск внутри модуля ограничен модулем");
        has(output, "[модуль] /Языки/Основы", "поиск внутри папки находит её модуль");
        has(output, "f ТЕКСТ - найти здесь", "подсказка про f в дереве");
        check(!output.contains("Ошибка"), "поиск в дереве без ошибок");
    }

    private static void testCliSearchEscape() {
        System.out.println("-- CLI: экранирование в поиске");
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Module m = service.createModule("Тест", service.rootFolder());
        service.answer(service.createCard("Queue", "Тема", "очередь", m), Rating.GOOD);
        String output = runCliWith(service, String.join("\n", "8", "\\q", "0", "q", "0") + "\n");
        has(output, "Найдено: 1", "\\q ищет букву q");
        has(output, "[карта]  Queue", "найдена карта с q");
        check(output.split("Что искать\\?", -1).length - 1 == 2, "одиночный q после результатов выходит из поиска");
    }

    private static void testCliSearchActions() {
        System.out.println("-- CLI: действия из поиска");
        String script = String.join("\n", "н",
                "8", "класс", "d 1", "д", "q", "0");
        String output = runCliWith(serviceWithDuplicates(), script + "\n");
        has(output, "Найдено: 3", "до удаления три результата");
        has(output, "Карта удалена.", "карта удалена из модуля, открытого из поиска");
        has(output, "Найдено: 2", "после удаления список обновился");
    }

    private static void testCliMoving() {
        System.out.println("-- CLI: перемещение");
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Folder root = service.rootFolder();
        Folder prog = service.createFolder("Программирование", root);
        Folder langs = service.createFolder("Языки", root);
        service.createFolder("Вложенная", prog);
        Module basics = service.createModule("Основы", prog);
        service.answer(service.createCard("класс", "Тема", "Шаблон", basics), Rating.GOOD);
        service.createModule("Японский", langs);

        String script = String.join("\n", "6",
                "m 2", "1", ".",          // папка Языки -> внутрь Программирования
                "1",                      // открыть Программирование
                "m 3", "1", "1", ".",     // модуль Основы -> в Вложенная
                "m 1", "1", "1", ".",     // Вложенная -> в саму себя: ошибка
                "q", "0");
        String output = runCliWith(service, script + "\n");
        has(output, "Перемещено: /Языки -> /Программирование/Языки", "перемещение папки");
        has(output, "Перемещено: /Программирование/Основы -> /Программирование/Вложенная/Основы", "перемещение модуля");
        has(output, "Нельзя поместить папку внутрь самой себя", "цикл отклонён без выхода из просмотра");
        has(output, "m N - переместить", "подсказка про перемещение");
        check(service.pathOf(service.findFolder(langs.id()).orElseThrow()).equals("/Программирование/Языки"),
                "в хранилище папка действительно перемещена");
        check(service.cards(service.findModule(basics.id()).orElseThrow()).size() == 1, "карты перемещённого модуля на месте");
    }

    private static void testMoving() {
        System.out.println("-- Moving");
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Folder root = service.rootFolder();
        Folder a = service.createFolder("A", root);
        Folder b = service.createFolder("B", root);
        Folder sub = service.createFolder("Sub", a);
        Folder deep = service.createFolder("Deep", sub);
        Module m = service.createModule("M", a);
        Module md = service.createModule("D", deep);
        Card c = service.createCard("Q", "Тема", "A1", m);
        service.createCard("Q2", "Тема", "A2", md);

        Folder movedA = service.moveFolder(a, b);
        check(movedA.id() == a.id() && service.pathOf(movedA).equals("/B/A"), "папка перемещена");
        check(service.pathOf(m).equals("/B/A/M"), "модуль поехал вместе с папкой");
        check(service.pathOf(deep).equals("/B/A/Sub/Deep"), "вложенные папки поехали");
        check(service.summarize(movedA).cards() == 2, "карты на месте");

        throwsIae(() -> service.moveFolder(a, deep), "нельзя в собственную вложенную папку");
        throwsIae(() -> service.moveFolder(a, a), "нельзя в саму себя");
        throwsIae(() -> service.moveFolder(a, b), "уже находится в этой папке");
        throwsIae(() -> service.moveModule(m, a), "модуль уже в этой папке");

        Folder other = service.createFolder("Other", root);
        service.createFolder("Sub", other);
        throwsIae(() -> service.moveFolder(sub, other), "повтор названия в целевой папке");

        Module movedM = service.moveModule(m, other);
        check(service.pathOf(movedM).equals("/Other/M"), "модуль перемещён");
        Card answered = service.answer(c, ru.kiryu.demo.repetitionmodel.Rating.GOOD);
        Card movedC = service.moveCard(answered, md);
        check(movedC.moduleId() == md.id() && movedC.state().equals(answered.state()),
                "карта перемещена, прогресс сохранён");
        throwsIae(() -> service.moveCard(movedC, md), "карта уже в этом модуле");
        service.createCard("Q", "Тема", "dup", movedM);
        throwsIae(() -> service.moveCard(movedC, movedM), "повтор названия карты в целевом модуле");
    }

    // ================= изменение и удаление

    private static void testEditing() {
        System.out.println("-- Editing");
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Folder root = service.rootFolder();
        Folder a = service.createFolder("A", root);
        Folder b = service.createFolder("B", root);

        throwsIae(() -> service.renameFolder(b, "a"), "повтор названия папки (без учёта регистра)");
        Folder renamed = service.renameFolder(b, "C");
        check(renamed.id() == b.id() && renamed.name().equals("C"), "переименование папки сохраняет id");
        check(service.renameFolder(renamed, "c").name().equals("c"), "можно изменить только регистр");
        throwsIae(() -> service.renameFolder(root, "X"), "корень переименовать нельзя");
        throwsIae(() -> service.renameFolder(a, "  "), "пустое название");

        Module m = service.createModule("M", a);
        service.createModule("M2", a);
        throwsIae(() -> service.renameModule(m, "m2"), "повтор названия модуля");
        service.createFolder("Zed", a);
        throwsIae(() -> service.renameModule(m, "zed"), "название модуля не должно совпадать с подпапкой в той же папке");
        check(service.renameModule(m, "M1").name().equals("M1"), "переименование модуля");

        Card c1 = service.createCard("q1", "Тема", "a1", m);
        Card c2 = service.createCard("q2", "Тема", "a2", m);
        Card answered = service.answer(c1, Rating.GOOD);
        throwsIae(() -> service.renameCard(c1, "Q2"), "повтор названия карты");

        Card keep = service.changeCardBody(c1, "новый текст", false);
        check(keep.body().equals("новый текст") && keep.state().equals(answered.state()), "содержимое изменено, прогресс сохранён");
        Card stale = service.renameCard(c1, "q1b");   // c1 — устаревшая копия: свежее содержимое не должно пропасть
        check(stale.body().equals("новый текст") && stale.name().equals("q1b"), "устаревшая копия не затирает изменения");
        Card reset = service.changeCardBody(c1, "ещё текст", true);
        check(reset.state().equals(new SM2().initialState(service.now())) && reset.body().equals("ещё текст"),
                "обнуление прогресса: карта снова новая");
        check(c2.state() != null && service.cards(m).size() == 2, "соседние карты не затронуты");

        Folder sub = service.createFolder("Sub", a);
        Module deep = service.createModule("Deep", sub);
        service.createCard("d1", "Тема", "x", deep);
        var summary = service.summarize(a);
        check(summary.folders() == 2 && summary.modules() == 3 && summary.cards() == 3 && !summary.isEmpty(),
                "сводка содержимого папки считает все уровни");
        check(service.summarize(m).cards() == 2 && service.summarize(service.createModule("Empty", a)).isEmpty(),
                "сводка модуля");

        service.deleteFolder(a);
        check(service.subfolders(root).size() == 1 && service.modules(root).isEmpty() && service.cards(m).isEmpty()
                && service.cards(deep).isEmpty() && service.findFolder(sub.id()).isEmpty(), "каскадное удаление папки");
        throwsIae(() -> service.deleteFolder(root), "корень удалить нельзя");
    }

    private static void testCliEditDelete() {
        System.out.println("-- CLI: изменение и удаление");
        StudyService service = new StudyService(new InMemoryConnection(), new SM2(), fixedTime());
        Folder root = service.rootFolder();
        Folder langs = service.createFolder("Языки", root);
        Folder prog = service.createFolder("Программирование", root);
        Module extra = service.createModule("Лишний", prog);
        Module basics = service.createModule("Основы", prog);
        service.createModule("Японский", langs);
        service.answer(service.createCard("икс", "Тема", "игрек", extra), Rating.GOOD);
        Card c1 = service.answer(service.createCard("класс", "Тема", "Шаблон объекта", basics), Rating.GOOD);
        service.answer(service.createCard("объект", "Тема", "Экземпляр класса", basics), Rating.GOOD);
        service.answer(service.createCard("метод", "Тема", "Функция класса", basics), Rating.GOOD);

        String script = String.join("\n",
                "6",
                "e 2", "Иностранные языки",                   // папка «Языки» стала «Иностранные языки» (теперь первая)
                "e 2", "иностранные языки", "",               // повтор названия: ошибка, отмена
                "2", "2",                                     // открыть «Программирование», затем модуль «Основы»
                "1", "1", "Тема новая", "2", "Новый шаблон", "д", "0", // карта 1: тема; содержание с обнулением; назад
                "2", "2", "Новый экземпляр", "н", "0",         // карта 2: содержание, прогресс оставить; назад
                "e 1", "объект", "Класс (ООП)",               // повтор названия карты, затем новое название
                "d 3", "д",                                   // удалить карту 3
                "0",                                          // наверх из модуля
                "d 1", "н",                                   // модуль «Лишний»: отказ
                "d 1", "д",                                   // модуль «Лишний»: удалить
                "0",                                          // наверх, в корень
                "d 1", "д",                                   // папка «Иностранные языки» с модулем внутри
                "0",                                          // выход из просмотра
                "н",                                          // отказ от повторения (обнулённая карта в очереди)
                "0");
        String output = runCliWith(service, script + "\n");

        has(output, "Название изменено: 'Иностранные языки'.", "переименование папки");
        has(output, "уже существует в этом месте", "повтор названия не принимается");
        has(output, "Содержание изменено. Прогресс обнулён.", "изменение содержания с обнулением");
        has(output, "Тема изменена. Прогресс запоминания не затронут.", "изменение темы");
        has(output, "Содержание:", "страница карты");
        has(output, "Содержание изменено. Прогресс сохранён.", "изменение содержания без обнуления");
        has(output, "Название изменено: 'Класс (ООП)'.", "переименование карты после ошибки");
        has(output, "Карта удалена.", "удаление карты");
        has(output, "Модуль /Программирование/Лишний содержит карт: 1.", "сводка перед удалением модуля");
        has(output, "ВНИМАНИЕ: все карты модуля будут удалены", "предупреждение для модуля");
        has(output, "Отменено.", "отказ от удаления");
        has(output, "Модуль удалён.", "удаление модуля");
        has(output, "содержит: папок 0, модулей 1, карт 0.", "сводка перед удалением папки");
        has(output, "ВНИМАНИЕ: всё содержимое будет удалено", "предупреждение для папки");
        has(output, "Папка удалена.", "удаление папки");
        has(output, "Подошло время повторения", "обнулённая карта попала в очередь");
        has(output, "До встречи!", "выход");

        check(service.subfolders(root).size() == 1 && service.subfolders(root).get(0).name().equals("Программирование"),
                "папка удалена, остальные на месте");
        check(service.modules(prog).size() == 1 && service.modules(prog).get(0).name().equals("Основы"), "модуль «Лишний» удалён");
        var cards = service.cards(basics);
        check(cards.size() == 2 && cards.get(0).name().equals("Класс (ООП)") && cards.get(0).body().equals("Новый шаблон")
                && cards.get(1).name().equals("объект") && cards.get(1).body().equals("Новый экземпляр"),
                "названия и содержание карт в хранилище");
        check(cards.get(0).topic().equals("Тема новая") && cards.get(1).topic().equals("Тема"), "тема изменилась только у первой карты");
        check(cards.get(0).state().equals(new SM2().initialState(service.now())), "у первой карты прогресс обнулён");
        check(cards.get(1).state().due().equals(T0.plusDays(1)) && !cards.get(1).state().equals(new SM2().initialState(T0)),
                "у второй карты прогресс сохранён");
        check(c1.state() != null, "исходная копия карты не изменилась (неизменяемость record)");
    }

    // ================= помощники

    private static void check(boolean condition, String name) {
        checks++;
        if (!condition) {
            failures++;
            System.out.println("  ПРОВАЛ: " + name);
        }
    }

    private static void has(String output, String fragment, String name) {
        checks++;
        if (!output.contains(fragment)) {
            failures++;
            System.out.println("  ПРОВАЛ: " + name + " (нет фрагмента «" + fragment + "»)");
            System.out.println("---- вывод ----");
            System.out.println(output);
            System.out.println("---------------");
        }
    }

    private static void throwsIae(Runnable action, String name) {
        checks++;
        try {
            action.run();
            failures++;
            System.out.println("  ПРОВАЛ: ожидалось IllegalArgumentException: " + name);
        } catch (IllegalArgumentException expected) {
            // ожидаемо
        }
    }
}
