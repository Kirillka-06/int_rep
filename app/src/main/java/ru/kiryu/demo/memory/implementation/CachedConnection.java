package ru.kiryu.demo.memory.implementation;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Общая основа реализаций, которые держат все данные в памяти: вся логика запросов и проверок
 * живёт здесь. Наследники добавляют только способ сохранения:
 * <ul>
 *   <li>при старте читают данные и передают их через {@code restore...};</li>
 *   <li>переопределяют {@code on...Saved} / {@code on...Deleted}, чтобы записать изменение на диск.</li>
 * </ul>
 * {@link InMemoryConnection} ничего не переопределяет, поэтому ничего и не сохраняет.
 */
public abstract class CachedConnection implements MemoryConnection {

    protected static final long ROOT_ID = 1;

    private final Map<Long, Folder> folders = new LinkedHashMap<>();
    private final Map<Long, Module> modules = new LinkedHashMap<>();
    private final Map<Long, Card> cards = new LinkedHashMap<>();
    private final Map<String, String> settings = new LinkedHashMap<>();

    private final Folder root = new Folder(ROOT_ID, null, "Корень");
    private long nextFolderId = ROOT_ID + 1;
    private long nextModuleId = 1;
    private long nextCardId = 1;

    protected CachedConnection() {
        folders.put(ROOT_ID, root);
    }

    // ================= хуки для наследников (по умолчанию ничего не делают)

    protected void onFolderSaved(Folder folder) {
    }

    protected void onModuleSaved(Module module) {
    }

    protected void onCardSaved(Card card) {
    }

    protected void onFolderDeleted(Folder folder) {
    }

    protected void onModuleDeleted(Module module) {
    }

    protected void onCardDeleted(Card card) {
    }

    protected void onSettingChanged(String key, String value) {
    }

    // ================= загрузка данных наследниками (без проверок и хуков)

    protected final void restore(Folder folder) {
        if (folder.id() == ROOT_ID) {
            return; // корень существует всегда
        }
        folders.put(folder.id(), folder);
        nextFolderId = Math.max(nextFolderId, folder.id() + 1);
    }

    protected final void restore(Module module) {
        modules.put(module.id(), module);
        nextModuleId = Math.max(nextModuleId, module.id() + 1);
    }

    protected final void restore(Card card) {
        cards.put(card.id(), card);
        nextCardId = Math.max(nextCardId, card.id() + 1);
    }

    protected final void restoreSetting(String key, String value) {
        settings.put(key, value);
    }

    // ================= MemoryConnection: корень и сохранение

    @Override
    public Folder rootFolder() {
        return root;
    }

    @Override
    public Folder save(Folder folder) {
        Objects.requireNonNull(folder, "folder");
        if (folder.id() == ROOT_ID) {
            throw new IllegalArgumentException("Корневую папку нельзя изменять");
        }
        if (folder.parentId() == null) {
            throw new IllegalArgumentException("У папки должна быть родительская папка");
        }
        if (!folder.isNew() && !folders.containsKey(folder.id())) {
            throw new IllegalArgumentException("Папка не найдена: id=" + folder.id());
        }
        if (!folders.containsKey(folder.parentId())) {
            throw new IllegalArgumentException("Родительская папка не найдена: id=" + folder.parentId());
        }
        for (Long current = folder.parentId(); current != null; current = folders.get(current).parentId()) {
            if (current == folder.id()) {
                throw new IllegalArgumentException("Нельзя поместить папку внутрь самой себя");
            }
        }
        requireUnique(folder.name(), "Папка или модуль",
                directoryNames(folder.parentId(), 0, folder.id()));

        Folder saved = folder.isNew() ? folder.withId(nextFolderId++) : folder;
        folders.put(saved.id(), saved);
        onFolderSaved(saved);
        return saved;
    }

    @Override
    public Module save(Module module) {
        Objects.requireNonNull(module, "module");
        if (!module.isNew() && !modules.containsKey(module.id())) {
            throw new IllegalArgumentException("Модуль не найден: id=" + module.id());
        }
        if (!folders.containsKey(module.folderId())) {
            throw new IllegalArgumentException("Папка не найдена: id=" + module.folderId());
        }
        requireUnique(module.name(), "Папка или модуль",
                directoryNames(module.folderId(), module.id(), 0));

        Module saved = module.isNew() ? module.withId(nextModuleId++) : module;
        modules.put(saved.id(), saved);
        onModuleSaved(saved);
        return saved;
    }

    @Override
    public Card save(Card card) {
        Objects.requireNonNull(card, "card");
        if (card.state() == null) {
            throw new IllegalArgumentException("У карты не задано состояние повторения");
        }
        if (!card.isNew() && !cards.containsKey(card.id())) {
            throw new IllegalArgumentException("Карта не найдена: id=" + card.id());
        }
        if (!modules.containsKey(card.moduleId())) {
            throw new IllegalArgumentException("Модуль не найден: id=" + card.moduleId());
        }
        List<String> siblings = new ArrayList<>();
        for (Card other : cards.values()) {
            if (other.moduleId() == card.moduleId() && other.id() != card.id()) {
                siblings.add(other.name());
            }
        }
        requireUnique(card.name(), "Карта", siblings);

        Card saved = card.isNew() ? card.withId(nextCardId++) : card;
        cards.put(saved.id(), saved);
        onCardSaved(saved);
        return saved;
    }

    // ================= поиск

    @Override
    public Optional<Card> findCard(long id) {
        return Optional.ofNullable(cards.get(id));
    }

    @Override
    public Optional<Module> findModule(long id) {
        return Optional.ofNullable(modules.get(id));
    }

    @Override
    public Optional<Folder> findFolder(long id) {
        return Optional.ofNullable(folders.get(id));
    }

    @Override
    public List<Card> findCards(Module module) {
        return cards.values().stream().filter(c -> c.moduleId() == module.id()).toList();
    }

    @Override
    public List<Module> findModules(Folder folder) {
        return modules.values().stream().filter(m -> m.folderId() == folder.id()).toList();
    }

    @Override
    public List<Folder> findSubfolders(Folder folder) {
        return folders.values().stream()
                .filter(f -> f.parentId() != null && f.parentId() == folder.id())
                .toList();
    }

    @Override
    public List<Card> findAllCards() {
        return List.copyOf(cards.values());
    }

    @Override
    public List<Card> findDueCards(LocalDateTime until) {
        return cards.values().stream()
                .filter(c -> c.state() != null && !c.state().due().isAfter(until))
                .sorted(Comparator.comparing((Card c) -> c.state().due()).thenComparingLong(Card::id))
                .toList();
    }

    @Override
    public List<Card> findCardsByName(String name) {
        return cards.values().stream().filter(c -> c.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Card> findCardsByName(String name, Module module) {
        return findCards(module).stream().filter(c -> c.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Module> findModulesByName(String name) {
        return modules.values().stream().filter(m -> m.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Module> findModulesByName(String name, Folder folder) {
        return findModules(folder).stream().filter(m -> m.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Folder> findFoldersByName(String name) {
        return folders.values().stream().filter(f -> f.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Folder> findFoldersByName(String name, Folder parent) {
        return findSubfolders(parent).stream().filter(f -> f.name().equalsIgnoreCase(name.strip())).toList();
    }

    @Override
    public List<Folder> searchFolders(String text) {
        String needle = normalize(text);
        return folders.values().stream()
                .filter(f -> !f.isRoot() && normalize(f.name()).contains(needle))
                .toList();
    }

    @Override
    public List<Module> searchModules(String text) {
        String needle = normalize(text);
        return modules.values().stream().filter(m -> normalize(m.name()).contains(needle)).toList();
    }

    @Override
    public List<Card> searchCards(String text) {
        String needle = normalize(text);
        return cards.values().stream()
                .filter(c -> normalize(c.name()).contains(needle) || normalize(c.topic()).contains(needle)
                        || normalize(c.body()).contains(needle))
                .toList();
    }

    // ================= удаление

    @Override
    public void delete(Card card) {
        Card removed = cards.remove(card.id());
        if (removed != null) {
            onCardDeleted(removed);
        }
    }

    @Override
    public void delete(Module module) {
        Module stored = modules.get(module.id());
        if (stored == null) {
            return;
        }
        for (Card card : findCards(stored)) {
            delete(card);
        }
        modules.remove(stored.id());
        onModuleDeleted(stored);
    }

    @Override
    public void delete(Folder folder) {
        if (folder.id() == ROOT_ID) {
            throw new IllegalArgumentException("Корневую папку нельзя удалить");
        }
        Folder stored = folders.get(folder.id());
        if (stored == null) {
            return;
        }
        for (Folder sub : findSubfolders(stored)) {
            delete(sub);
        }
        for (Module module : findModules(stored)) {
            delete(module);
        }
        folders.remove(stored.id());
        onFolderDeleted(stored);
    }

    // ================= настройки и закрытие

    @Override
    public Optional<String> getSetting(String key) {
        return Optional.ofNullable(settings.get(key));
    }

    @Override
    public void setSetting(String key, String value) {
        settings.put(key, value);
        onSettingChanged(key, value);
    }

    @Override
    public void close() {
    }

    // ================= внутренние помощники

    /** Приводит текст к виду, пригодному для сравнения без учёта регистра. */
    private static String normalize(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    /** Имена всего, что лежит в папке (подпапки и модули), кроме указанных самих объектов. */
    private List<String> directoryNames(long folderId, long exceptModuleId, long exceptFolderId) {
        List<String> names = new ArrayList<>();
        for (Folder f : folders.values()) {
            if (f.parentId() != null && f.parentId() == folderId && f.id() != exceptFolderId) {
                names.add(f.name());
            }
        }
        for (Module m : modules.values()) {
            if (m.folderId() == folderId && m.id() != exceptModuleId) {
                names.add(m.name());
            }
        }
        return names;
    }

    private static void requireUnique(String name, String kind, Collection<String> siblingNames) {
        for (String sibling : siblingNames) {
            if (sibling.equalsIgnoreCase(name)) {
                throw new IllegalArgumentException(kind + " '" + name + "' уже существует в этом месте");
            }
        }
    }
}
