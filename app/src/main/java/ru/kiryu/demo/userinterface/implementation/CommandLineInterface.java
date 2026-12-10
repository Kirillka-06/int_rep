package ru.kiryu.demo.userinterface.implementation;

import ru.kiryu.demo.objects.Card;
import ru.kiryu.demo.objects.Folder;
import ru.kiryu.demo.objects.Module;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.service.ScheduleEntry;
import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.userinterface.UserInterface;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Консольный интерфейс. Работает в одном потоке, ввод блокирующий. */
public class CommandLineInterface implements UserInterface {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE_TIME_SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern RELATIVE_TIME =
            Pattern.compile("^([+-])(\\d+)([dhmдчм])$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Опоздание меньше этого порога считается 'время пришло', а не 'вы опоздали'. */
    private static final Duration LATE_THRESHOLD = Duration.ofMinutes(1);
    private static final int DEFAULT_SCHEDULE_DAYS = 7;

    private final StudyService service;
    private final BufferedReader in;
    private final PrintStream out;

    /** Карты, о которых пользователю уже сообщили (ключ: id и время повторения). */
    private final Set<String> notified = new HashSet<>();

    public CommandLineInterface(StudyService service) {
        this(service,
                new BufferedReader(new InputStreamReader(System.in, ConsoleEncoding.input())),
                new PrintStream(new FileOutputStream(FileDescriptor.out), true, ConsoleEncoding.output()));
    }

    /** Конструктор для тестов и нестандартных потоков ввода-вывода. */
    public CommandLineInterface(StudyService service, BufferedReader in, PrintStream out) {
        this.service = service;
        this.in = in;
        this.out = out;
    }

    private static final class InputClosedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    // ================= главный цикл

    @Override
    public void run() {
        try {
            boolean running = true;
            while (running) {
                try {
                    offerDueReview();
                    printMenu();
                    running = handle(readLine("> "));
                } catch (IllegalArgumentException e) {
                    out.println("Ошибка: " + e.getMessage());
                }
            }
            out.println("До встречи!");
        } catch (InputClosedException e) {
            out.println();
            out.println("Ввод закрыт, выход.");
        }
    }

    private void printMenu() {
        out.println();
        out.println("=== Интервальное повторение ===");
        out.println("Сейчас: " + fmt(service.now()) + "   Модель: " + service.modelName());
        out.println(" 1. Создать новую карту");
        out.println(" 2. Создать новый модуль");
        out.println(" 3. Создать новую папку");
        out.println(" 4. Посмотреть расписание");
        out.println(" 5. Изменить текущие дату и время");
        out.println(" 6. Просмотр материалов");
        out.println(" 7. Повторение материалов");
        out.println(" 0. Выход");
    }

    /** @return false, если пользователь выбрал выход */
    private boolean handle(String command) {
        switch (command) {
            case "1" -> createCard();
            case "2" -> createModule();
            case "3" -> createFolder();
            case "4" -> showSchedule();
            case "5" -> changeTime();
            case "6" -> browseMaterials();
            case "7" -> reviewMenu();
            case "0" -> {
                return false;
            }
            case "" -> {
            }
            default -> out.println("Неизвестная команда: " + command);
        }
        return true;
    }

    // ================= ввод

    /**
     * Единственное место, где читается ввод. Сейчас чтение блокирующее, поэтому о наступлении
     * времени повторения программа узнаёт между командами (см. offerDueReview). Чтобы прерывать
     * ожидание ввода, достаточно заменить тело метода на опрос {@code System.in.available()}
     * в цикле с проверкой {@code service.hasDue()} - это по-прежнему один поток.
     */
    private String readLine(String prompt) {
        while (true) {
            out.print(prompt);
            out.flush();
            String line;
            try {
                line = in.readLine();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (line == null) {
                throw new InputClosedException();
            }
            if (line.indexOf((char) 0xFFFD) >= 0) {
                // символ-заглушка: байты ввода прочитаны не в той кодировке, сохранять такой текст нельзя
                out.println("Не удалось распознать введённые символы: кодировка консоли не совпадает"
                        + " с кодировкой программы.");
                out.println("Запустите с параметром -Dapp.encoding=Cp866 (или Cp1251, UTF-8), см. README.");
                out.println("Console encoding mismatch: run with -Dapp.encoding=Cp866 (or Cp1251, UTF-8).");
                continue;
            }
            return line.strip();
        }
    }

    private boolean askYesNo(String question) {
        while (true) {
            String answer = readLine(question + " (д/н или y/n): ").toLowerCase();
            if (List.of("д", "да", "y", "yes").contains(answer)) {
                return true;
            }
            if (List.of("н", "нет", "n", "no").contains(answer)) {
                return false;
            }
            out.println("Ответьте 'д' или 'н'.");
        }
    }

    /** @return индекс (с нуля) или -1, если строка не число от 1 до size */
    private static int parseIndex(String text, int size) {
        try {
            int number = Integer.parseInt(text);
            return number >= 1 && number <= size ? number - 1 : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Спрашивает номер из списка; -1, если пользователь отказался или ошибся. */
    private int chooseIndex(String prompt, int size) {
        String text = readLine(prompt);
        if (text.isEmpty()) {
            return -1;
        }
        int index = parseIndex(text, size);
        if (index < 0) {
            out.println("Нет такого номера.");
        }
        return index;
    }

    // ================= прерывание: подошло время повторения

    private void offerDueReview() {
        List<Card> due = service.dueCards();
        boolean hasNew = due.stream().anyMatch(c -> !notified.contains(key(c)));
        if (!hasNew) {
            return;
        }
        due.forEach(c -> notified.add(key(c)));
        out.println();
        out.println("*** Подошло время повторения: карт в очереди - " + due.size() + " ***");
        printLateness(due);
        if (askYesNo("Начать повторение сейчас?")) {
            reviewCards(due);
        } else {
            out.println("Хорошо. Карты остаются в очереди - начать можно в пункте 7.");
        }
    }

    private static String key(Card card) {
        return card.id() + "@" + card.state().due();
    }

    private void printLateness(List<Card> due) {
        Duration worst = due.stream().map(service::overdue).max(Duration::compareTo).orElse(Duration.ZERO);
        if (worst.compareTo(LATE_THRESHOLD) >= 0) {
            out.println("Вы опоздали: самая давняя карта ждёт уже " + fmtDuration(worst) + ".");
        }
    }

    // ================= создание

    private void createCard() {
        out.println("-- Новая карта --");
        String name = readLine("Название / вопрос (Enter - отмена): ");
        if (name.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        String body = readLine("Содержимое / ответ (Enter - отмена): ");
        if (body.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        out.println("Выберите модуль для карты (его можно создать здесь же):");
        Optional<Module> module = pickModule(true);
        if (module.isEmpty()) {
            out.println("Отменено, карта не сохранена.");
            return;
        }
        while (true) {
            try {
                Card card = service.createCard(name, body, module.get());
                out.println("Карта '" + card.name() + "' создана в " + service.pathOf(module.get()) + ".");
                return;
            } catch (IllegalArgumentException e) {
                out.println("Ошибка: " + e.getMessage());
                name = readLine("Другое название (Enter - отмена): ");
                if (name.isEmpty()) {
                    out.println("Отменено, карта не сохранена.");
                    return;
                }
            }
        }
    }

    private void createModule() {
        out.println("-- Новый модуль --");
        out.println("Выберите папку, в которой он будет создан:");
        Optional<Folder> parent = pickFolder();
        if (parent.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        String name = readLine("Название модуля (Enter - отмена): ");
        if (name.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        Module module = service.createModule(name, parent.get());
        out.println("Модуль создан: " + service.pathOf(module));
    }

    private void createFolder() {
        out.println("-- Новая папка --");
        out.println("Выберите папку, внутри которой она будет создана:");
        Optional<Folder> parent = pickFolder();
        if (parent.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        String name = readLine("Название папки (Enter - отмена): ");
        if (name.isEmpty()) {
            out.println("Отменено.");
            return;
        }
        Folder folder = service.createFolder(name, parent.get());
        out.println("Папка создана: " + service.pathOf(folder));
    }

    // ================= навигация по дереву

    private void printLevel(Folder current, List<Folder> subfolders, List<Module> modules, boolean modulesNumbered) {
        out.println();
        out.println("Папка: " + service.pathOf(current));
        for (int i = 0; i < subfolders.size(); i++) {
            out.printf("  %d. [папка] %s%n", i + 1, subfolders.get(i).name());
        }
        for (int i = 0; i < modules.size(); i++) {
            if (modulesNumbered) {
                out.printf("  %d. [модуль] %s%n", subfolders.size() + i + 1, modules.get(i).name());
            } else {
                out.printf("     [модуль] %s%n", modules.get(i).name());
            }
        }
        if (subfolders.isEmpty() && modules.isEmpty()) {
            out.println("  (пусто)");
        }
    }

    /** Выбор папки: номер открывает папку, '.' выбирает текущую. */
    private Optional<Folder> pickFolder() {
        Folder current = service.rootFolder();
        while (true) {
            List<Folder> subfolders = service.subfolders(current);
            printLevel(current, subfolders, service.modules(current), false);
            out.println("  номер - открыть папку, . - выбрать эту папку"
                    + (current.isRoot() ? "" : ", .. - наверх") + ", 0 - отмена");
            String command = readLine("> ");
            if (command.equals("0")) {
                return Optional.empty();
            }
            if (command.equals(".")) {
                return Optional.of(current);
            }
            if (command.equals("..") && !current.isRoot()) {
                current = service.parent(current).orElse(service.rootFolder());
                continue;
            }
            int index = parseIndex(command, subfolders.size());
            if (index >= 0) {
                current = subfolders.get(index);
            } else {
                out.println("Не понял команду.");
            }
        }
    }

    /** Выбор модуля: номер открывает папку или выбирает модуль, '+' создаёт модуль в текущей папке. */
    private Optional<Module> pickModule(boolean allowCreate) {
        Folder current = service.rootFolder();
        while (true) {
            List<Folder> subfolders = service.subfolders(current);
            List<Module> modules = service.modules(current);
            printLevel(current, subfolders, modules, true);
            out.println("  номер - открыть папку / выбрать модуль"
                    + (allowCreate ? ", + - создать модуль здесь" : "")
                    + (current.isRoot() ? "" : ", .. - наверх") + ", 0 - отмена");
            String command = readLine("> ");
            if (command.equals("0")) {
                return Optional.empty();
            }
            if (command.equals("..") && !current.isRoot()) {
                current = service.parent(current).orElse(service.rootFolder());
                continue;
            }
            if (command.equals("+") && allowCreate) {
                String name = readLine("Название нового модуля (Enter - отмена): ");
                if (name.isEmpty()) {
                    continue;
                }
                try {
                    return Optional.of(service.createModule(name, current));
                } catch (IllegalArgumentException e) {
                    out.println("Ошибка: " + e.getMessage());
                    continue;
                }
            }
            int index = parseIndex(command, subfolders.size() + modules.size());
            if (index < 0) {
                out.println("Не понял команду.");
            } else if (index < subfolders.size()) {
                current = subfolders.get(index);
            } else {
                return Optional.of(modules.get(index - subfolders.size()));
            }
        }
    }

    // ================= просмотр материалов (без теста)

    private void browseMaterials() {
        out.println("-- Просмотр материалов --");
        out.println("Выберите модуль:");
        Optional<Module> module = pickModule(false);
        if (module.isEmpty()) {
            return;
        }
        List<Card> cards = service.cards(module.get());
        out.println();
        out.println("Модуль " + service.pathOf(module.get()) + ", карт: " + cards.size());
        if (cards.isEmpty()) {
            out.println("  (в модуле пока нет карт)");
        }
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            out.printf("%d. %s%n   %s%n   следующее повторение: %s%n",
                    i + 1, card.name(), card.body(), fmt(card.state().due()));
        }
    }

    // ================= расписание

    private void showSchedule() {
        String text = readLine("На сколько дней вперёд показать расписание? (Enter = "
                + DEFAULT_SCHEDULE_DAYS + "): ");
        int days = DEFAULT_SCHEDULE_DAYS;
        if (!text.isEmpty()) {
            try {
                days = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                days = 0;
            }
            if (days < 1) {
                throw new IllegalArgumentException("Нужно целое число дней, не меньше 1");
            }
        }
        LocalDateTime now = service.now();
        List<ScheduleEntry> entries = service.upcoming(days);
        out.println();
        out.println("Расписание на " + days + " дн. (сейчас " + fmt(now) + ")");
        if (entries.isEmpty()) {
            out.println("  На этот период повторений нет.");
            service.nextDue().ifPresentOrElse(
                    next -> out.println("  Ближайшее повторение: " + fmt(next) + "."),
                    () -> out.println("  Карт пока нет."));
            return;
        }
        List<ScheduleEntry> waiting = entries.stream().filter(ScheduleEntry::alreadyDue).toList();
        if (!waiting.isEmpty()) {
            out.println("Ждут повторения сейчас (" + waiting.size() + "):");
            for (ScheduleEntry e : waiting) {
                Duration late = Duration.between(e.due(), now);
                out.println("  " + e.card().name() + "  [" + e.modulePath() + "]"
                        + (late.compareTo(LATE_THRESHOLD) >= 0 ? "  - опоздание " + fmtDuration(late) : ""));
            }
        }
        Map<LocalDate, List<ScheduleEntry>> byDay = entries.stream()
                .filter(e -> !e.alreadyDue())
                .collect(Collectors.groupingBy(e -> e.due().toLocalDate(), TreeMap::new, Collectors.toList()));
        for (Map.Entry<LocalDate, List<ScheduleEntry>> day : byDay.entrySet()) {
            out.println(day.getKey() + " (" + day.getValue().size() + "):");
            for (ScheduleEntry e : day.getValue()) {
                out.println("  " + e.due().format(TIME) + "  " + e.card().name() + "  [" + e.modulePath() + "]");
            }
        }
    }

    // ================= смена времени

    private void changeTime() {
        out.println("Текущее время программы: " + fmt(service.now()));
        out.println("Форматы: 2026-12-31 18:30  |  2026-12-31 (время суток не меняется)  |  "
                + "+3d, +5h, +30m, -1d (сдвиг)  |  сброс (реальное время)");
        String text = readLine("Новое время (Enter - отмена): ");
        if (text.isEmpty()) {
            return;
        }
        if (text.equalsIgnoreCase("сброс")) {
            service.resetTime();
        } else {
            service.setNow(parseTime(text, service.now()));
        }
        out.println("Время программы: " + fmt(service.now()));
    }

    private static LocalDateTime parseTime(String text, LocalDateTime now) {
        Matcher relative = RELATIVE_TIME.matcher(text);
        if (relative.matches()) {
            long amount = Long.parseLong(relative.group(2));
            if (relative.group(1).equals("-")) {
                amount = -amount;
            }
            return switch (relative.group(3).toLowerCase()) {
                case "d", "д" -> now.plusDays(amount);
                case "h", "ч" -> now.plusHours(amount);
                default -> now.plusMinutes(amount);
            };
        }
        for (DateTimeFormatter format : List.of(DATE_TIME, DATE_TIME_SECONDS)) {
            try {
                return LocalDateTime.parse(text, format);
            } catch (DateTimeParseException ignored) {
                // пробуем следующий формат
            }
        }
        try {
            return LocalDate.parse(text).atTime(now.toLocalTime());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Не удалось разобрать дату и время: " + text);
        }
    }

    // ================= повторение

    private void reviewMenu() {
        List<Card> due = service.dueCards();
        if (due.isEmpty()) {
            Optional<LocalDateTime> next = service.nextDue();
            if (next.isPresent()) {
                out.println("Время повторения ещё не подошло. Ближайшее - " + fmt(next.get())
                        + " (через " + fmtDuration(Duration.between(service.now(), next.get())) + ").");
            } else {
                out.println("Карт пока нет - создайте первую в пункте 1.");
            }
            return;
        }
        out.println("К повторению готово карт: " + due.size() + ".");
        printLateness(due);
        out.println("Что повторять?");
        out.println(" 1. Все карты (" + due.size() + ")");
        out.println(" 2. Выбрать модуль");
        out.println(" 3. Выбрать карту");
        out.println(" 0. Назад");
        switch (readLine("> ")) {
            case "1" -> reviewCards(due);
            case "2" -> reviewByModule(due);
            case "3" -> reviewSingleCard(due);
            default -> {
            }
        }
    }

    private void reviewByModule(List<Card> due) {
        Map<Long, List<Card>> byModule = due.stream()
                .collect(Collectors.groupingBy(Card::moduleId, LinkedHashMap::new, Collectors.toList()));
        List<Long> moduleIds = new ArrayList<>(byModule.keySet());
        for (int i = 0; i < moduleIds.size(); i++) {
            long id = moduleIds.get(i);
            String path = service.findModule(id).map(m -> service.pathOf(m)).orElse("?");
            out.printf("  %d. %s - карт: %d%n", i + 1, path, byModule.get(id).size());
        }
        int index = chooseIndex("Номер модуля (Enter - назад): ", moduleIds.size());
        if (index >= 0) {
            reviewCards(byModule.get(moduleIds.get(index)));
        }
    }

    private void reviewSingleCard(List<Card> due) {
        for (int i = 0; i < due.size(); i++) {
            Card card = due.get(i);
            Duration late = service.overdue(card);
            out.printf("  %d. %s  [%s]%s%n", i + 1, card.name(), service.modulePathOf(card),
                    late.compareTo(LATE_THRESHOLD) >= 0 ? "  - опоздание " + fmtDuration(late) : "");
        }
        int index = chooseIndex("Номер карты (Enter - назад): ", due.size());
        if (index >= 0) {
            reviewCards(List.of(due.get(index)));
        }
    }

    /** Сессия повторения: вопрос, ответ, оценка. Неоценённые карты остаются в очереди. */
    private void reviewCards(List<Card> queue) {
        Map<Rating, Integer> counts = new EnumMap<>(Rating.class);
        int answered = 0;
        out.println();
        out.println("=== Повторение: карт - " + queue.size() + " (q - закончить в любой момент) ===");
        for (int i = 0; i < queue.size(); i++) {
            Card card = queue.get(i);
            out.println();
            out.printf("Карта %d из %d  [%s]%n", i + 1, queue.size(), service.modulePathOf(card));
            Duration late = service.overdue(card);
            if (late.compareTo(LATE_THRESHOLD) >= 0) {
                out.println("(опоздание: " + fmtDuration(late) + ")");
            }
            out.println("Вопрос: " + card.name());
            if (readLine("[Enter - показать ответ, q - закончить] ").equalsIgnoreCase("q")) {
                break;
            }
            out.println("Ответ:  " + card.body());
            Rating rating = askRating();
            if (rating == null) {
                break;
            }
            Card saved = service.answer(card, rating);
            counts.merge(rating, 1, Integer::sum);
            answered++;
            LocalDateTime next = saved.state().due();
            out.println("Следующее повторение: " + fmt(next)
                    + " (через " + fmtDuration(Duration.between(service.now(), next)) + ")");
        }
        out.println();
        out.println("Повторение закончено. Оценено карт: " + answered + " из " + queue.size() + ".");
        if (answered > 0) {
            out.println("Снова: " + counts.getOrDefault(Rating.AGAIN, 0)
                    + ", трудно: " + counts.getOrDefault(Rating.HARD, 0)
                    + ", хорошо: " + counts.getOrDefault(Rating.GOOD, 0)
                    + ", легко: " + counts.getOrDefault(Rating.EASY, 0));
        }
        if (answered < queue.size()) {
            out.println("Неоценённые карты остаются в очереди.");
        }
    }

    /** @return оценка или null, если пользователь решил закончить сессию */
    private Rating askRating() {
        while (true) {
            String answer = readLine("Как вспомнили? 1 - снова, 2 - трудно, 3 - хорошо, 4 - легко (q - закончить): ")
                    .toLowerCase();
            switch (answer) {
                case "1" -> {
                    return Rating.AGAIN;
                }
                case "2" -> {
                    return Rating.HARD;
                }
                case "3" -> {
                    return Rating.GOOD;
                }
                case "4" -> {
                    return Rating.EASY;
                }
                case "q" -> {
                    return null;
                }
                default -> out.println("Введите число от 1 до 4 или q.");
            }
        }
    }

    // ================= форматирование

    private static String fmt(LocalDateTime time) {
        return time.format(DATE_TIME);
    }

    /** Длительность в виде '2 д 3 ч', '1 ч 30 мин', 'менее минуты'. */
    private static String fmtDuration(Duration duration) {
        Duration d = duration.isNegative() ? duration.negated() : duration;
        long days = d.toDays();
        int hours = d.toHoursPart();
        int minutes = d.toMinutesPart();
        List<String> parts = new ArrayList<>();
        if (days > 0) {
            parts.add(days + " д");
        }
        if (hours > 0) {
            parts.add(hours + " ч");
        }
        if (minutes > 0 && days == 0) {
            parts.add(minutes + " мин");
        }
        return parts.isEmpty() ? "менее минуты" : String.join(" ", parts);
    }
}
