package ru.kiryu.demo.memory;

import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Хранилище данных. Все реализации (в памяти, JSON, дерево папок, БД) соблюдают один контракт:
 * <ul>
 *   <li>{@code save}: {@code id == 0} создаёт объект, иначе обновляет; возвращается сохранённый
 *       объект с присвоенным id;</li>
 *   <li>родитель (модуль у карты, папка у модуля и папки) должен существовать;
 *       у карты должно быть задано состояние повторения;</li>
 *   <li>внутри одной папки имена модулей и папок не повторяются, внутри одного модуля не повторяются
 *       названия карт (без учёта регистра);</li>
 *   <li>ошибки в данных сообщаются через {@link IllegalArgumentException} с понятным текстом;</li>
 *   <li>удаление модуля и папки каскадное.</li>
 * </ul>
 */
public interface MemoryConnection extends AutoCloseable {

    /** Корневая папка: обычный объект, у которого {@code parentId == null}. */
    Folder rootFolder();

    // ---- создание и изменение

    Card save(Card card);

    Module save(Module module);

    Folder save(Folder folder);

    /** Сохраняет несколько карт. Реализации с транзакциями (БД) переопределяют метод и делают его атомарным. */
    default void saveAll(Collection<Card> cards) {
        for (Card card : cards) {
            save(card);
        }
    }

    // ---- поиск по id

    Optional<Card> findCard(long id);

    Optional<Module> findModule(long id);

    Optional<Folder> findFolder(long id);

    // ---- содержимое узлов дерева

    List<Card> findCards(Module module);

    List<Module> findModules(Folder folder);

    List<Folder> findSubfolders(Folder folder);

    // ---- запросы по всему дереву

    List<Card> findAllCards();

    /** Карты, у которых {@code due <= until}, от самой давней к самой свежей. */
    List<Card> findDueCards(LocalDateTime until);

    // ---- поиск по названию (без учёта регистра, точное совпадение)

    List<Card> findCardsByName(String name);

    List<Card> findCardsByName(String name, Module module);

    List<Module> findModulesByName(String name);

    List<Module> findModulesByName(String name, Folder folder);

    List<Folder> findFoldersByName(String name);

    List<Folder> findFoldersByName(String name, Folder parent);

    // ---- поиск по части названия (без учёта регистра)

    /** Папки, в названии которых есть указанный текст. Корневая папка не ищется. */
    List<Folder> searchFolders(String text);

    /** Модули, в названии которых есть указанный текст. */
    List<Module> searchModules(String text);

    /** Карты, в названии или в содержимом которых есть указанный текст. */
    List<Card> searchCards(String text);

    // ---- удаление

    void delete(Card card);

    /** Удаляет модуль вместе с его картами. */
    void delete(Module module);

    /** Удаляет папку вместе со всем содержимым. Корневую папку удалить нельзя. */
    void delete(Folder folder);

    // ---- настройки (активная модель повторения, смещение времени и т.п.)

    Optional<String> getSetting(String key);

    void setSetting(String key, String value);

    @Override
    void close();
}
