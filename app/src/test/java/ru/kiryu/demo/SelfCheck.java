package ru.kiryu.demo;

import ru.kiryu.demo.memory.implementation.InMemoryConnection;
import ru.kiryu.demo.objects.Card;
import ru.kiryu.demo.objects.Folder;
import ru.kiryu.demo.objects.Module;
import ru.kiryu.demo.objects.state.CardReviewState;
import ru.kiryu.demo.objects.state.FSRSState;
import ru.kiryu.demo.objects.state.SM2State;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;
import ru.kiryu.demo.repetitionmodel.implementation.SM2;
import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.time.TimeProvider;
import ru.kiryu.demo.userinterface.implementation.CommandLineInterface;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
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
        testMemoryContract();
        testService();
        testCliScenario();
        testCliErrorsAndEof();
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

    private static void testMemoryContract() {
        System.out.println("-- Memory");
        InMemoryConnection memory = new InMemoryConnection();
        SM2State state = new SM2State(T0, null, 2.5, 0, 0);

        Folder root = memory.rootFolder();
        check(root.isRoot(), "корень существует и у него нет родителя");

        Folder langs = memory.save(Folder.draft("Языки", root));
        Module english = memory.save(Module.draft("Английский", langs));
        Card apple = memory.save(Card.draft("apple", "яблоко").withModuleId(english.id()).withState(state));
        check(langs.id() > 0 && english.id() > 0 && apple.id() > 0, "id присваиваются");
        check(memory.findCard(apple.id()).isPresent() && memory.findCard(999).isEmpty(), "findCard / Optional");
        check(memory.findCards(english).size() == 1, "findCards по модулю");

        throwsIae(() -> memory.save(Card.draft("x", "y").withModuleId(english.id())), "карта без состояния");
        throwsIae(() -> memory.save(Card.draft("x", "y").withState(state)), "карта без модуля");
        throwsIae(() -> memory.save(Card.draft("x", "y").withModuleId(777).withState(state)), "карта в несуществующий модуль");
        throwsIae(() -> memory.save(Card.draft("APPLE", "z").withModuleId(english.id()).withState(state)), "дубль названия карты (без учёта регистра)");
        throwsIae(() -> memory.save(Module.draft("английский", langs)), "дубль модуля");
        throwsIae(() -> memory.save(Folder.draft("Английский", langs)), "папка с именем существующего модуля");
        throwsIae(() -> memory.save(new Folder(0, null, "Без родителя")), "папка без родителя");
        throwsIae(() -> memory.save(langs.withParentId(langs.id())), "папка внутри самой себя");
        Folder deep = memory.save(Folder.draft("Глубже", langs));
        throwsIae(() -> memory.save(langs.withParentId(deep.id())), "перенос папки в своего потомка");
        throwsIae(() -> memory.delete(root), "удаление корня");

        Card renamed = memory.save(apple.withState(new SM2State(T0.plusDays(1), T0, 2.5, 1, 1)));
        check(renamed.id() == apple.id() && memory.findAllCards().size() == 1, "save существующей карты обновляет, а не дублирует");

        memory.save(Card.draft("pear", "груша").withModuleId(english.id())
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
        Card card = service.createCard("apple", "яблоко", module);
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
                "1", "apple", "яблоко", "2", "",      // карта в «Английский» (папка 1, модуль 2)
                "н",                                  // отказ начинать повторение сразу
                "7", "1", "", "3",                    // повторение всех карт: ответ, оценка GOOD
                "4", "",                              // расписание на 7 дней
                "5", "+2d",                           // сдвиг времени на 2 дня
                "д", "", "4",                         // повторение по предложению, оценка EASY
                "6", "2",                             // просмотр материалов, модуль «Английский»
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
