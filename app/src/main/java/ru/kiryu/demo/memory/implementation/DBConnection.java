package ru.kiryu.demo.memory.implementation;

import ru.kiryu.demo.memory.MemoryConnection;
import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Заглушка: хранение в базе данных.
 * <p>
 * План: таблицы folder(id, parent_id), module(id, folder_id), card(id, module_id, due, ...),
 * sm2_state(card_id PK/FK, ...), fsrs_state(card_id PK/FK, ...), settings(key, value).
 * {@code save(card)} пишет состояние в таблицу по его типу и удаляет строку из другой;
 * {@code saveAll} делается одной транзакцией; {@code findDueCards} опирается на индекс по {@code due}.
 */
public class DBConnection implements MemoryConnection {

    public DBConnection(String url) {
        throw notImplemented();
    }

    private static UnsupportedOperationException notImplemented() {
        return new UnsupportedOperationException("DBConnection ещё не реализован");
    }

    @Override public Folder rootFolder() { throw notImplemented(); }
    @Override public Card save(Card card) { throw notImplemented(); }
    @Override public Module save(Module module) { throw notImplemented(); }
    @Override public Folder save(Folder folder) { throw notImplemented(); }
    @Override public void saveAll(Collection<Card> cards) { throw notImplemented(); }
    @Override public Optional<Card> findCard(long id) { throw notImplemented(); }
    @Override public Optional<Module> findModule(long id) { throw notImplemented(); }
    @Override public Optional<Folder> findFolder(long id) { throw notImplemented(); }
    @Override public List<Card> findCards(Module module) { throw notImplemented(); }
    @Override public List<Module> findModules(Folder folder) { throw notImplemented(); }
    @Override public List<Folder> findSubfolders(Folder folder) { throw notImplemented(); }
    @Override public List<Card> findAllCards() { throw notImplemented(); }
    @Override public List<Card> findDueCards(LocalDateTime until) { throw notImplemented(); }
    @Override public List<Card> findCardsByName(String name) { throw notImplemented(); }
    @Override public List<Card> findCardsByName(String name, Module module) { throw notImplemented(); }
    @Override public List<Module> findModulesByName(String name) { throw notImplemented(); }
    @Override public List<Module> findModulesByName(String name, Folder folder) { throw notImplemented(); }
    @Override public List<Folder> findFoldersByName(String name) { throw notImplemented(); }
    @Override public List<Folder> findFoldersByName(String name, Folder parent) { throw notImplemented(); }
    @Override public List<Folder> searchFolders(String text) { throw notImplemented(); }
    @Override public List<Module> searchModules(String text) { throw notImplemented(); }
    @Override public List<Card> searchCards(String text) { throw notImplemented(); }
    @Override public void delete(Card card) { throw notImplemented(); }
    @Override public void delete(Module module) { throw notImplemented(); }
    @Override public void delete(Folder folder) { throw notImplemented(); }
    @Override public Optional<String> getSetting(String key) { throw notImplemented(); }
    @Override public void setSetting(String key, String value) { throw notImplemented(); }
    @Override public void close() { }
}
