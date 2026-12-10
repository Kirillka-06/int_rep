package ru.kiryu.demo.service;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.objects.Card;
import ru.kiryu.demo.objects.Folder;
import ru.kiryu.demo.objects.Module;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;
import ru.kiryu.demo.time.TimeProvider;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Вся логика программы между интерфейсом и хранилищем.
 * Единственный класс, который знает сразу про память, модель повторения и часы.
 * Пока класс небольшой, он один; если разрастётся, его можно разделить на
 * материалы / повторение / расписание, а интерфейс почти не изменится.
 */
public class StudyService {

    private static final String SETTING_OFFSET = "time.offsetSeconds";
    private static final String SETTING_MODEL = "model";

    private static final Comparator<String> BY_NAME = String.CASE_INSENSITIVE_ORDER;

    private final MemoryConnection memory;
    private final TimeProvider time;
    private RepetitionModel model;

    public StudyService(MemoryConnection memory, RepetitionModel model, TimeProvider time) {
        this.memory = Objects.requireNonNull(memory);
        this.model = Objects.requireNonNull(model);
        this.time = Objects.requireNonNull(time);
        memory.getSetting(SETTING_OFFSET).ifPresent(value -> {
            try {
                time.setOffset(Duration.ofSeconds(Long.parseLong(value)));
            } catch (NumberFormatException ignored) {
                // повреждённая настройка: работаем по реальному времени
            }
        });
    }

    // ================= материалы

    public Folder rootFolder() {
        return memory.rootFolder();
    }

    public List<Folder> subfolders(Folder folder) {
        return memory.findSubfolders(folder).stream()
                .sorted(Comparator.comparing(Folder::name, BY_NAME)).toList();
    }

    public List<Module> modules(Folder folder) {
        return memory.findModules(folder).stream()
                .sorted(Comparator.comparing(Module::name, BY_NAME)).toList();
    }

    /** Карты модуля в порядке создания. */
    public List<Card> cards(Module module) {
        return memory.findCards(module);
    }

    public Optional<Folder> parent(Folder folder) {
        return folder.parentId() == null ? Optional.empty() : memory.findFolder(folder.parentId());
    }

    public Optional<Module> findModule(long id) {
        return memory.findModule(id);
    }

    public Folder createFolder(String name, Folder parent) {
        return memory.save(Folder.draft(name, parent));
    }

    public Module createModule(String name, Folder parent) {
        return memory.save(Module.draft(name, parent));
    }

    /** Создаёт карту в модуле и задаёт ей начальное состояние повторения текущей моделью. */
    public Card createCard(String name, String body, Module module) {
        Card card = Card.draft(name, body)
                .withModuleId(module.id())
                .withState(model.initialState(time.now()));
        return memory.save(card);
    }

    /** Путь к папке вида "/Языки/Японский"; для корня "/". */
    public String pathOf(Folder folder) {
        Deque<String> names = new ArrayDeque<>();
        Folder current = folder;
        while (current != null && !current.isRoot()) {
            names.addFirst(current.name());
            current = parent(current).orElse(null);
        }
        return "/" + String.join("/", names);
    }

    public String pathOf(Module module) {
        String base = memory.findFolder(module.folderId()).map(f -> pathOf(f)).orElse("?");
        return base.equals("/") ? "/" + module.name() : base + "/" + module.name();
    }

    public String modulePathOf(Card card) {
        return memory.findModule(card.moduleId()).map(m -> pathOf(m)).orElse("?");
    }

    // ================= повторение

    public boolean hasDue() {
        return !memory.findDueCards(time.now()).isEmpty();
    }

    /** Все карты, время которых пришло, самые давние первыми. */
    public List<Card> dueCards() {
        return memory.findDueCards(time.now());
    }

    public List<Card> dueCards(Module module) {
        return dueCards().stream().filter(c -> c.moduleId() == module.id()).toList();
    }

    /** Самое раннее время повторения среди всех карт (может быть и в прошлом). */
    public Optional<LocalDateTime> nextDue() {
        return memory.findAllCards().stream()
                .map(c -> c.state().due())
                .min(Comparator.naturalOrder());
    }

    /** На сколько карта просрочена; ноль, если время ещё не пришло. */
    public Duration overdue(Card card) {
        Duration late = Duration.between(card.state().due(), time.now());
        return late.isNegative() ? Duration.ZERO : late;
    }

    /** Записывает ответ: пересчитывает состояние моделью и сохраняет карту. */
    public Card answer(Card card, Rating rating) {
        Card current = memory.findCard(card.id())
                .orElseThrow(() -> new IllegalArgumentException("Карта не найдена: " + card.name()));
        var newState = model.review(current.state(), rating, time.now());
        return memory.save(current.withState(newState));
    }

    // ================= расписание

    /** Карты, которые уже в очереди или придут в ближайшие {@code days} дней, по возрастанию времени. */
    public List<ScheduleEntry> upcoming(int days) {
        LocalDateTime now = time.now();
        return memory.findDueCards(now.plusDays(days)).stream()
                .map(c -> new ScheduleEntry(c.state().due(), c, modulePathOf(c), !c.state().due().isAfter(now)))
                .toList();
    }

    // ================= время

    public LocalDateTime now() {
        return time.now();
    }

    public void setNow(LocalDateTime target) {
        time.setNow(target);
        saveOffset();
    }

    public void resetTime() {
        time.reset();
        saveOffset();
    }

    private void saveOffset() {
        memory.setSetting(SETTING_OFFSET, String.valueOf(time.offset().getSeconds()));
    }

    // ================= модель повторения

    public String modelName() {
        return model.name();
    }

    /**
     * Переключает алгоритм: переводит состояния всех карт в формат новой модели.
     * Операцию можно безопасно повторить после сбоя: уже переведённые состояния не меняются.
     * Название модели записывается последним.
     */
    public void switchModel(RepetitionModel newModel) {
        Objects.requireNonNull(newModel);
        LocalDateTime now = time.now();
        List<Card> converted = memory.findAllCards().stream()
                .map(c -> c.withState(newModel.convert(c.state(), now)))
                .toList();
        memory.saveAll(converted);
        memory.setSetting(SETTING_MODEL, newModel.name());
        this.model = newModel;
    }
}
