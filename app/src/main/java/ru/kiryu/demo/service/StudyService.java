package ru.kiryu.demo.service;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Entity;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.repetitionmodel.Rating;
import ru.kiryu.demo.repetitionmodel.RepetitionModel;
import ru.kiryu.demo.time.TimeProvider;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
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

    public Optional<Card> findCard(long id) {
        return memory.findCard(id);
    }

    public Optional<Folder> findFolder(long id) {
        return memory.findFolder(id);
    }

    public Folder createFolder(String name, Folder parent) {
        return memory.save(Folder.draft(name, parent));
    }

    public Module createModule(String name, Folder parent) {
        return memory.save(Module.draft(name, parent));
    }

    /** Создаёт карту в модуле и задаёт ей начальное состояние повторения текущей моделью. */
    public Card createCard(String name, String topic, String body, Module module) {
        Card card = Card.draft(name, topic, body)
                .withModuleId(module.id())
                .withState(model.initialState(time.now()));
        return memory.save(card);
    }

    // ---- единый доступ к папкам, модулям и картам как к Entity (для дерева просмотра)

    /** Содержимое папки (сначала папки, затем модули) или модуля (карты). Для карты пусто. */
    public List<Entity> children(Entity container) {
        List<Entity> result = new ArrayList<>();
        if (container instanceof Folder folder) {
            result.addAll(subfolders(folder));
            result.addAll(modules(folder));
        } else if (container instanceof Module module) {
            result.addAll(cards(module));
        }
        return result;
    }

    /** Где лежит объект: папка для папки и модуля, модуль для карты; у корня пусто. */
    public Optional<Entity> parentOf(Entity entity) {
        if (entity instanceof Folder folder) {
            return parent(folder).map(f -> (Entity) f);
        }
        if (entity instanceof Module module) {
            return memory.findFolder(module.folderId()).map(f -> (Entity) f);
        }
        if (entity instanceof Card card) {
            return memory.findModule(card.moduleId()).map(m -> (Entity) m);
        }
        return Optional.empty();
    }

    /** Актуальная копия объекта из хранилища (пусто, если его уже удалили). */
    public Optional<Entity> reload(Entity entity) {
        if (entity instanceof Folder) {
            return memory.findFolder(entity.id()).map(f -> (Entity) f);
        }
        if (entity instanceof Module) {
            return memory.findModule(entity.id()).map(m -> (Entity) m);
        }
        return memory.findCard(entity.id()).map(c -> (Entity) c);
    }

    /** Путь к объекту; для карты это путь модуля и название карты. */
    public String pathOf(Entity entity) {
        if (entity instanceof Folder folder) {
            return pathOf(folder);
        }
        if (entity instanceof Module module) {
            return pathOf(module);
        }
        Card card = (Card) entity;
        return modulePathOf(card) + "/" + card.name();
    }

    public ContentSummary summarize(Entity entity) {
        if (entity instanceof Folder folder) {
            return summarize(folder);
        }
        if (entity instanceof Module module) {
            return summarize(module);
        }
        return new ContentSummary(0, 0, 0);
    }

    public Entity rename(Entity entity, String newName) {
        if (entity instanceof Folder folder) {
            return renameFolder(folder, newName);
        }
        if (entity instanceof Module module) {
            return renameModule(module, newName);
        }
        return renameCard((Card) entity, newName);
    }

    /** Перемещает папку или модуль в папку, карту в модуль (вложенное переезжает вместе с ними). */
    public Entity move(Entity entity, Entity target) {
        if (entity instanceof Folder folder && target instanceof Folder to) {
            return moveFolder(folder, to);
        }
        if (entity instanceof Module module && target instanceof Folder to) {
            return moveModule(module, to);
        }
        if (entity instanceof Card card && target instanceof Module to) {
            return moveCard(card, to);
        }
        throw new IllegalArgumentException("Сюда это переместить нельзя");
    }

    public void delete(Entity entity) {
        if (entity instanceof Folder folder) {
            deleteFolder(folder);
        } else if (entity instanceof Module module) {
            deleteModule(module);
        } else {
            deleteCard((Card) entity);
        }
    }

    /** Лежит ли объект где-то внутри scope (на любой глубине); сам scope не считается. */
    public boolean isInside(Entity entity, Entity scope) {
        Optional<Entity> up = parentOf(entity);
        while (up.isPresent()) {
            Entity current = up.get();
            if (current.getClass() == scope.getClass() && current.id() == scope.id()) {
                return true;
            }
            up = parentOf(current);
        }
        return false;
    }

    // ---- изменение. Объекты перечитываются по id, чтобы устаревшая копия не затёрла свежие данные.
    // Повтор названия в той же папке или модуле даёт IllegalArgumentException.

    public Folder renameFolder(Folder folder, String newName) {
        Folder current = memory.findFolder(folder.id())
                .orElseThrow(() -> new IllegalArgumentException("Папка не найдена: " + folder.name()));
        return memory.save(current.withName(newName));
    }

    // ---- перемещение. Вложенное содержимое переезжает вместе с объектом, т.к. ссылается на него по id.
    // Проверки (цель существует, нет повтора названия, нет цикла) делает memory.save.

    public Folder moveFolder(Folder folder, Folder target) {
        Folder current = memory.findFolder(folder.id())
                .orElseThrow(() -> new IllegalArgumentException("Папка не найдена: " + folder.name()));
        if (current.parentId() != null && current.parentId() == target.id()) {
            throw new IllegalArgumentException("Папка уже находится в этой папке");
        }
        return memory.save(current.withParentId(target.id()));
    }

    public Module moveModule(Module module, Folder target) {
        Module current = memory.findModule(module.id())
                .orElseThrow(() -> new IllegalArgumentException("Модуль не найден: " + module.name()));
        if (current.folderId() == target.id()) {
            throw new IllegalArgumentException("Модуль уже находится в этой папке");
        }
        return memory.save(current.withFolderId(target.id()));
    }

    public Card moveCard(Card card, Module target) {
        Card current = memory.findCard(card.id())
                .orElseThrow(() -> new IllegalArgumentException("Карта не найдена: " + card.name()));
        if (current.moduleId() == target.id()) {
            throw new IllegalArgumentException("Карта уже находится в этом модуле");
        }
        return memory.save(current.withModuleId(target.id()));
    }

    public Module renameModule(Module module, String newName) {
        Module current = memory.findModule(module.id())
                .orElseThrow(() -> new IllegalArgumentException("Модуль не найден: " + module.name()));
        return memory.save(current.withName(newName));
    }

    public Card renameCard(Card card, String newName) {
        return memory.save(loadCard(card).withName(newName));
    }

    public Card changeCardTopic(Card card, String newTopic) {
        return memory.save(loadCard(card).withTopic(newTopic));
    }

    /**
     * Меняет содержание карты.
     *
     * @param resetProgress true: прогресс обнуляется (карта становится новой и сразу попадает в очередь),
     *                      false: состояние повторения остаётся прежним
     */
    public Card changeCardBody(Card card, String newBody, boolean resetProgress) {
        Card updated = loadCard(card).withBody(newBody);
        if (resetProgress) {
            updated = updated.withState(model.initialState(time.now()));
        }
        return memory.save(updated);
    }

    private Card loadCard(Card card) {
        return memory.findCard(card.id())
                .orElseThrow(() -> new IllegalArgumentException("Карта не найдена: " + card.name()));
    }

    // ---- удаление (модули и папки удаляются вместе со всем содержимым)

    /** Что находится внутри папки на всех уровнях вложенности (для предупреждения перед удалением). */
    public ContentSummary summarize(Folder folder) {
        int folders = 0;
        int modules = 0;
        int cards = 0;
        for (Folder sub : memory.findSubfolders(folder)) {
            ContentSummary inner = summarize(sub);
            folders += 1 + inner.folders();
            modules += inner.modules();
            cards += inner.cards();
        }
        for (Module module : memory.findModules(folder)) {
            modules++;
            cards += memory.findCards(module).size();
        }
        return new ContentSummary(folders, modules, cards);
    }

    public ContentSummary summarize(Module module) {
        return new ContentSummary(0, 0, memory.findCards(module).size());
    }

    public void deleteFolder(Folder folder) {
        memory.delete(folder);
    }

    public void deleteModule(Module module) {
        memory.delete(module);
    }

    public void deleteCard(Card card) {
        memory.delete(card);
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

    // ================= поиск

    /**
     * Ищет по части названия среди папок, модулей и карт (у карт ещё по теме и содержанию),
     * без учёта регистра. Сначала идут папки, затем модули, затем карты; внутри группы по пути и названию.
     * Объекты с одинаковым названием различаются по пути.
     */
    public List<SearchResult> search(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Введите текст для поиска");
        }
        String query = text.strip();
        Comparator<SearchResult> order = Comparator
                .comparing(SearchResult::path, BY_NAME)
                .thenComparing(SearchResult::name, BY_NAME);

        List<SearchResult> results = new ArrayList<>();
        memory.searchFolders(query).stream()
                .map(f -> new SearchResult(f, pathOf(f)))
                .sorted(order).forEach(results::add);
        memory.searchModules(query).stream()
                .map(m -> new SearchResult(m, pathOf(m)))
                .sorted(order).forEach(results::add);
        memory.searchCards(query).stream()
                .map(c -> new SearchResult(c, modulePathOf(c)))
                .sorted(order).forEach(results::add);
        return results;
    }

    /** Поиск только внутри папки или модуля (рекурсивно); сама папка или модуль в результаты не входят. */
    public List<SearchResult> search(String text, Entity scope) {
        return search(text).stream().filter(r -> isInside(r.entity(), scope)).toList();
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
