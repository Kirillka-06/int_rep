package ru.kiryu.demo.memory.implementation;

import ru.kiryu.demo.entity.Card;
import ru.kiryu.demo.entity.Folder;
import ru.kiryu.demo.entity.Module;
import ru.kiryu.demo.entity.state.CardReviewState;
import ru.kiryu.demo.entity.state.FSRSState;
import ru.kiryu.demo.entity.state.SM2State;
import ru.kiryu.demo.memory.MemoryConnection;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/**
 * Хранилище в PostgreSQL. Ничего не загружает в память: каждый метод интерфейса - это запрос к базе
 * (переход по папкам, поиск родителя, "назад" - запросы по id и parent_id).
 * <p>
 * Структура таблиц описана в {@code schema.sql}. Правила контракта {@link MemoryConnection} проверяются
 * в Java (понятные сообщения) и дополнительно защищены ограничениями самой базы (уникальные индексы,
 * внешние ключи с каскадным удалением). Каждый публичный метод выполняется в одной транзакции.
 * <p>
 * Подключение создаётся через {@link #open(Config, boolean)}: если в базе нет таблиц программы, они либо
 * создаются, либо выбрасывается {@link SchemaException} - решение принимает вызывающий код.
 */
public final class DBConnection implements MemoryConnection {

    public static final int SCHEMA_VERSION = 1;

    private static final long ROOT_ID = 1;
    private static final List<String> TABLES =
            List.of("schema_info", "settings", "folders", "modules", "cards", "sm2_state", "fsrs_state");

    private static final String CARD_SELECT = "SELECT c.id, c.module_id, c.name, c.topic, c.body, c.due,"
            + " c.last_review, s.ease_factor, s.interval_days, s.repetitions, f.stability, f.difficulty, f.lapses"
            + " FROM cards c LEFT JOIN sm2_state s ON s.card_id = c.id LEFT JOIN fsrs_state f ON f.card_id = c.id ";
    private static final String FOLDER_SELECT = "SELECT id, parent_id, name FROM folders ";
    private static final String MODULE_SELECT = "SELECT id, folder_id, name FROM modules ";

    // ================= параметры подключения, состояние структуры, ошибки

    /**
     * Параметры подключения. Пароль не попадает в {@code toString}.
     */
    public record Config(String url, String user, String password) {

        public static final String DEFAULT_DATABASE = "interval_repetition";

        /**
         * Читает переменные окружения (или файл .env): {@code DB_URL} целиком или {@code DB_HOST} (localhost),
         * {@code DB_PORT} (5432), {@code DB_NAME} (interval_repetition); а также {@code DB_USER}
         * (postgres) и {@code DB_PASSWORD}. Один и тот же код работает и с локальным PostgreSQL,
         * и с контейнером (в контейнере порт опубликован на localhost).
         *
         * @param urlOverride адрес из параметра командной строки; перекрывает переменные окружения
         */
        public static Config fromEnvironment(String urlOverride) {
            String url = urlOverride;
            if (url == null || url.isBlank()) {
                url = env("DB_URL", null);
            }
            if (url == null) {
                url = "jdbc:postgresql://" + env("DB_HOST", "localhost") + ":" + env("DB_PORT", "5433")
                        + "/" + env("DB_NAME", DEFAULT_DATABASE);
            }
            return new Config(url, env("DB_USER", "postgres"), env("DB_PASSWORD", "change_me"));
        }

        public Config withUrl(String newUrl) {
            return new Config(newUrl, user, password);
        }

        public Config withCredentials(String newUser, String newPassword) {
            return new Config(url, newUser, newPassword);
        }

        @Override
        public String toString() {
            return "Config[url=" + url + ", user=" + user + ", password=***]";
        }

        /** Переменная окружения; если её нет, значение из файла .env; иначе запасное значение. */
        private static String env(String name, String fallback) {
            String value = System.getenv(name);
            if (value == null || value.isBlank()) {
                value = DOT_ENV.get(name);
            }
            return value == null || value.isBlank() ? fallback : value.strip();
        }

        /**
         * Файл .env в текущей папке или на уровень выше (Gradle запускает программу из app/, а .env лежит
         * в корне проекта). Формат: строки KEY=VALUE, # начинает комментарий.
         */
        private static final java.util.Map<String, String> DOT_ENV = loadDotEnv();

        private static java.util.Map<String, String> loadDotEnv() {
            java.util.Map<String, String> values = new java.util.HashMap<>();
            for (String location : List.of(".env", "../.env")) {
                java.nio.file.Path file = java.nio.file.Path.of(location);
                if (!java.nio.file.Files.isRegularFile(file)) {
                    continue;
                }
                try {
                    for (String line : java.nio.file.Files.readAllLines(file, StandardCharsets.UTF_8)) {
                        String text = line.strip();
                        int eq = text.indexOf('=');
                        if (text.isEmpty() || text.startsWith("#") || eq <= 0) {
                            continue;
                        }
                        String value = text.substring(eq + 1).strip();
                        if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                                || value.startsWith("'") && value.endsWith("'"))) {
                            value = value.substring(1, value.length() - 1);
                        }
                        values.putIfAbsent(text.substring(0, eq).strip(), value);
                    }
                } catch (IOException ignored) {
                    // нечитаемый .env равен отсутствующему
                }
                break;
            }
            return values;
        }
    }

    /** Что найдено в базе после подключения. */
    public enum SchemaStatus {
        /** Все таблицы программы на месте, версия подходит. */
        READY,
        /** Ни одной таблицы программы нет: их можно создать. */
        EMPTY,
        /** Таблицы есть, но не все или другой версии: создавать поверх нельзя. */
        INCOMPATIBLE
    }

    /** Ошибка работы с базой (нет подключения, сбой запроса). */
    public static class DatabaseException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        public DatabaseException(String message, Throwable cause) {
            super(message, cause);
        }

        public DatabaseException(String message) {
            super(message);
        }
    }

    /** Подключение удалось, но структура базы не готова к работе. */
    public static final class SchemaException extends DatabaseException {
        private static final long serialVersionUID = 1L;
        private final SchemaStatus status;

        SchemaException(SchemaStatus status, String message) {
            super(message);
            this.status = status;
        }

        public SchemaStatus status() {
            return status;
        }
    }

    // ================= открытие

    /**
     * Подключается и проверяет структуру.
     *
     * @param createIfEmpty true: если таблиц программы нет, создать их; false: выбросить
     *                      {@link SchemaException} со статусом {@link SchemaStatus#EMPTY}
     * @throws SchemaException   таблиц нет (и создавать не просили) или структура не подходит
     * @throws DatabaseException не удалось подключиться или выполнить запрос
     */
    public static DBConnection open(Config config, boolean createIfEmpty) {
        Connection connection = connect(config);
        try {
            SchemaStatus status;
            String reason = null;
            Set<String> present = presentTables(connection);
            if (present.isEmpty()) {
                status = SchemaStatus.EMPTY;
            } else if (!present.containsAll(TABLES)) {
                Set<String> missing = new HashSet<>(TABLES);
                missing.removeAll(present);
                status = SchemaStatus.INCOMPATIBLE;
                reason = "missing tables: " + String.join(", ", TABLES.stream().filter(missing::contains).toList());
            } else {
                int version = storedVersion(connection);
                status = version == SCHEMA_VERSION ? SchemaStatus.READY : SchemaStatus.INCOMPATIBLE;
                reason = "schema version " + version + ", expected " + SCHEMA_VERSION;
            }
            if (status == SchemaStatus.EMPTY && createIfEmpty) {
                createSchema(connection);
                status = SchemaStatus.READY;
            }
            if (status == SchemaStatus.EMPTY) {
                throw new SchemaException(status, "The database has no application tables");
            }
            if (status == SchemaStatus.INCOMPATIBLE) {
                throw new SchemaException(status, "Incompatible database structure: " + reason);
            }
            return new DBConnection(connection);
        } catch (SQLException e) {
            closeQuietly(connection);
            throw new DatabaseException("Database error: " + firstLine(e.getMessage()), e);
        } catch (RuntimeException e) {
            closeQuietly(connection);
            throw e;
        }
    }

    private static Connection connect(Config config) {
        Properties properties = new Properties();
        properties.setProperty("user", config.user());
        properties.setProperty("password", config.password());
        properties.setProperty("connectTimeout", "5");
        try {
            Connection connection = DriverManager.getConnection(config.url(), properties);
            connection.setAutoCommit(false);
            return connection;
        } catch (SQLException e) {
            String message = firstLine(e.getMessage());
            if (message.startsWith("No suitable driver")) {
                message = "PostgreSQL JDBC driver not found (check the org.postgresql:postgresql dependency) or the URL "
                        + "does not start with jdbc:postgresql://";
            }
            throw new DatabaseException(message, e);
        }
    }

    private static Set<String> presentTables(Connection connection) throws SQLException {
        Set<String> found = new HashSet<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT table_name FROM information_schema.tables"
                     + " WHERE table_schema = current_schema()")) {
            while (rs.next()) {
                String name = rs.getString(1);
                if (TABLES.contains(name)) {
                    found.add(name);
                }
            }
        }
        connection.commit();
        return found;
    }

    private static int storedVersion(Connection connection) throws SQLException {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT version FROM schema_info")) {
            int version = rs.next() ? rs.getInt(1) : -1;
            connection.commit();
            return version;
        }
    }

    private static void createSchema(Connection connection) throws SQLException {
        String script;
        try (InputStream stream = DBConnection.class.getResourceAsStream("schema.sql")) {
            if (stream == null) {
                throw new DatabaseException("schema.sql is missing from the application");
            }
            script = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DatabaseException("Could not read schema.sql: " + e.getMessage(), e);
        }
        try (Statement st = connection.createStatement()) {
            st.execute(script);
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        }
    }

    // ================= состояние объекта

    private final Connection connection;
    private final Folder root;

    private DBConnection(Connection connection) throws SQLException {
        this.connection = connection;
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(FOLDER_SELECT + "WHERE id = " + ROOT_ID)) {
            if (!rs.next()) {
                throw new SchemaException(SchemaStatus.INCOMPATIBLE, "The folders table has no root folder");
            }
            this.root = new Folder(ROOT_ID, null, rs.getString("name"));
            connection.commit();
        }
    }

    // ================= выполнение запросов

    @FunctionalInterface
    private interface SqlWork<T> {
        T run() throws SQLException;
    }

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    /** Одна транзакция: успех - commit, любая ошибка - rollback. */
    private <T> T tx(SqlWork<T> work) {
        try {
            T result = work.run();
            connection.commit();
            return result;
        } catch (SQLException e) {
            rollbackQuietly();
            throw translate(e);
        } catch (RuntimeException e) {
            rollbackQuietly();
            throw e;
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // соединение уже потеряно: сообщим об исходной ошибке
        }
    }

    private static RuntimeException translate(SQLException e) {
        if ("23505".equals(e.getSQLState())) {
            return new IllegalArgumentException("This name already exists here");
        }
        if ("23503".equals(e.getSQLState())) {
            return new IllegalArgumentException("Related object not found");
        }
        return new DatabaseException("Database error: " + firstLine(e.getMessage()), e);
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "unknown error";
        }
        int end = message.indexOf('\n');
        return (end < 0 ? message : message.substring(0, end)).strip();
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // нечего делать
        }
    }

    /** Параметры: null допустим только для timestamp (last_review). */
    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            if (params[i] == null) {
                ps.setNull(i + 1, Types.TIMESTAMP);
            } else {
                ps.setObject(i + 1, params[i]);
            }
        }
    }

    private <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapper.map(rs));
                }
                return result;
            }
        }
    }

    private int update(String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        }
    }

    private boolean exists(String sql, Object... params) throws SQLException {
        return !query(sql, rs -> 1, params).isEmpty();
    }

    private boolean idExists(String table, long id) throws SQLException {
        return exists("SELECT 1 FROM " + table + " WHERE id = ?", id);
    }

    /** INSERT ... RETURNING id. */
    private long insert(String sql, Object... params) throws SQLException {
        return query(sql, rs -> rs.getLong(1), params).get(0);
    }

    // ================= преобразование строк в объекты

    private static Folder mapFolder(ResultSet rs) throws SQLException {
        long parent = rs.getLong("parent_id");
        return new Folder(rs.getLong("id"), rs.wasNull() ? null : parent, rs.getString("name"));
    }

    private static Module mapModule(ResultSet rs) throws SQLException {
        return new Module(rs.getLong("id"), rs.getLong("folder_id"), rs.getString("name"));
    }

    private static Card mapCard(ResultSet rs) throws SQLException {
        long id = rs.getLong("id");
        LocalDateTime due = rs.getObject("due", LocalDateTime.class);
        LocalDateTime last = rs.getObject("last_review", LocalDateTime.class);
        CardReviewState state;
        if (rs.getObject("repetitions") != null) {
            state = new SM2State(due, last, rs.getDouble("ease_factor"),
                    rs.getInt("interval_days"), rs.getInt("repetitions"));
        } else if (rs.getObject("lapses") != null) {
            state = new FSRSState(due, last, rs.getDouble("stability"),
                    rs.getDouble("difficulty"), rs.getInt("lapses"));
        } else {
            throw new DatabaseException("Card id=" + id + " has no review state (database is corrupted)");
        }
        return new Card(id, rs.getLong("module_id"), rs.getString("name"), rs.getString("topic"),
                rs.getString("body"), state);
    }

    /** Название в нижнем регистре для сравнения и поиска (так же, как в CachedConnection). */
    private static String key(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    private static IllegalArgumentException duplicate(String kind, String name) {
        return new IllegalArgumentException(kind + " '" + name + "' already exists here");
    }

    // ================= MemoryConnection: корень и сохранение

    @Override
    public Folder rootFolder() {
        return root;
    }

    @Override
    public Folder save(Folder folder) {
        Objects.requireNonNull(folder, "folder");
        return tx(() -> {
            if (folder.id() == ROOT_ID) {
                throw new IllegalArgumentException("The root folder cannot be changed");
            }
            if (folder.parentId() == null) {
                throw new IllegalArgumentException("A folder must have a parent folder");
            }
            if (!folder.isNew() && !idExists("folders", folder.id())) {
                throw new IllegalArgumentException("Folder not found: id=" + folder.id());
            }
            if (!idExists("folders", folder.parentId())) {
                throw new IllegalArgumentException("Parent folder not found: id=" + folder.parentId());
            }
            if (!folder.isNew() && exists("WITH RECURSIVE ancestors(id, parent_id) AS ("
                    + " SELECT id, parent_id FROM folders WHERE id = ?"
                    + " UNION ALL SELECT f.id, f.parent_id FROM folders f JOIN ancestors a ON f.id = a.parent_id)"
                    + " SELECT 1 FROM ancestors WHERE id = ?", folder.parentId(), folder.id())) {
                throw new IllegalArgumentException("A folder cannot be placed inside itself");
            }
            String key = key(folder.name());
            if (nameTaken(folder.parentId(), key, folder.id(), 0)) {
                throw duplicate("Folder or module", folder.name());
            }
            if (folder.isNew()) {
                long id = insert("INSERT INTO folders (parent_id, name, name_key) VALUES (?, ?, ?) RETURNING id",
                        folder.parentId(), folder.name(), key);
                return folder.withId(id);
            }
            update("UPDATE folders SET parent_id = ?, name = ?, name_key = ? WHERE id = ?",
                    folder.parentId(), folder.name(), key, folder.id());
            return folder;
        });
    }

    @Override
    public Module save(Module module) {
        Objects.requireNonNull(module, "module");
        return tx(() -> {
            if (!module.isNew() && !idExists("modules", module.id())) {
                throw new IllegalArgumentException("Module not found: id=" + module.id());
            }
            if (!idExists("folders", module.folderId())) {
                throw new IllegalArgumentException("Folder not found: id=" + module.folderId());
            }
            String key = key(module.name());
            if (nameTaken(module.folderId(), key, 0, module.id())) {
                throw duplicate("Folder or module", module.name());
            }
            if (module.isNew()) {
                long id = insert("INSERT INTO modules (folder_id, name, name_key) VALUES (?, ?, ?) RETURNING id",
                        module.folderId(), module.name(), key);
                return module.withId(id);
            }
            update("UPDATE modules SET folder_id = ?, name = ?, name_key = ? WHERE id = ?",
                    module.folderId(), module.name(), key, module.id());
            return module;
        });
    }

    /** Занято ли имя в папке: подпапки и модули делят одно пространство имён. */
    private boolean nameTaken(long folderId, String key, long exceptFolderId, long exceptModuleId)
            throws SQLException {
        return exists("SELECT 1 WHERE EXISTS (SELECT 1 FROM folders WHERE parent_id = ? AND name_key = ? AND id <> ?)"
                        + " OR EXISTS (SELECT 1 FROM modules WHERE folder_id = ? AND name_key = ? AND id <> ?)",
                folderId, key, exceptFolderId, folderId, key, exceptModuleId);
    }

    @Override
    public Card save(Card card) {
        Objects.requireNonNull(card, "card");
        return tx(() -> saveCard(card));
    }

    /** Атомарно: либо сохранятся все карты, либо ни одной. */
    @Override
    public void saveAll(Collection<Card> cards) {
        tx(() -> {
            for (Card card : cards) {
                saveCard(Objects.requireNonNull(card, "card"));
            }
            return null;
        });
    }

    private Card saveCard(Card card) throws SQLException {
        if (card.state() == null) {
            throw new IllegalArgumentException("The card has no review state");
        }
        if (!card.isNew() && !idExists("cards", card.id())) {
            throw new IllegalArgumentException("Card not found: id=" + card.id());
        }
        if (!idExists("modules", card.moduleId())) {
            throw new IllegalArgumentException("Module not found: id=" + card.moduleId());
        }
        String key = key(card.name());
        if (exists("SELECT 1 FROM cards WHERE module_id = ? AND name_key = ? AND id <> ?",
                card.moduleId(), key, card.id())) {
            throw duplicate("Card", card.name());
        }
        String searchText = key + "\n" + key(card.topic()) + "\n" + key(card.body());
        CardReviewState state = card.state();
        long id;
        if (card.isNew()) {
            id = insert("INSERT INTO cards (module_id, name, name_key, topic, body, search_text, due, last_review)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
                    card.moduleId(), card.name(), key, card.topic(), card.body(), searchText,
                    state.due(), state.lastReview());
        } else {
            id = card.id();
            update("UPDATE cards SET module_id = ?, name = ?, name_key = ?, topic = ?, body = ?, search_text = ?,"
                            + " due = ?, last_review = ? WHERE id = ?",
                    card.moduleId(), card.name(), key, card.topic(), card.body(), searchText,
                    state.due(), state.lastReview(), id);
        }
        writeState(id, state);
        return card.withId(id);
    }

    /** Состояние пишется в таблицу своего алгоритма; строка в таблице другого алгоритма удаляется. */
    private void writeState(long cardId, CardReviewState state) throws SQLException {
        if (state instanceof SM2State s) {
            update("DELETE FROM fsrs_state WHERE card_id = ?", cardId);
            update("INSERT INTO sm2_state (card_id, ease_factor, interval_days, repetitions) VALUES (?, ?, ?, ?)"
                            + " ON CONFLICT (card_id) DO UPDATE SET ease_factor = EXCLUDED.ease_factor,"
                            + " interval_days = EXCLUDED.interval_days, repetitions = EXCLUDED.repetitions",
                    cardId, s.easeFactor(), s.intervalDays(), s.repetitions());
        } else if (state instanceof FSRSState s) {
            update("DELETE FROM sm2_state WHERE card_id = ?", cardId);
            update("INSERT INTO fsrs_state (card_id, stability, difficulty, lapses) VALUES (?, ?, ?, ?)"
                            + " ON CONFLICT (card_id) DO UPDATE SET stability = EXCLUDED.stability,"
                            + " difficulty = EXCLUDED.difficulty, lapses = EXCLUDED.lapses",
                    cardId, s.stability(), s.difficulty(), s.lapses());
        } else {
            throw new IllegalArgumentException("Unknown review state type: " + state);
        }
    }

    // ================= поиск по id и содержимое узлов

    @Override
    public Optional<Card> findCard(long id) {
        return tx(() -> query(CARD_SELECT + "WHERE c.id = ?", DBConnection::mapCard, id).stream().findFirst());
    }

    @Override
    public Optional<Module> findModule(long id) {
        return tx(() -> query(MODULE_SELECT + "WHERE id = ?", DBConnection::mapModule, id).stream().findFirst());
    }

    @Override
    public Optional<Folder> findFolder(long id) {
        return tx(() -> query(FOLDER_SELECT + "WHERE id = ?", DBConnection::mapFolder, id).stream().findFirst());
    }

    @Override
    public List<Card> findCards(Module module) {
        return tx(() -> query(CARD_SELECT + "WHERE c.module_id = ? ORDER BY c.id", DBConnection::mapCard, module.id()));
    }

    @Override
    public List<Module> findModules(Folder folder) {
        return tx(() -> query(MODULE_SELECT + "WHERE folder_id = ? ORDER BY id", DBConnection::mapModule, folder.id()));
    }

    @Override
    public List<Folder> findSubfolders(Folder folder) {
        return tx(() -> query(FOLDER_SELECT + "WHERE parent_id = ? ORDER BY id", DBConnection::mapFolder, folder.id()));
    }

    // ================= запросы по всему дереву

    @Override
    public List<Card> findAllCards() {
        return tx(() -> query(CARD_SELECT + "ORDER BY c.id", DBConnection::mapCard));
    }

    @Override
    public List<Card> findDueCards(LocalDateTime until) {
        return tx(() -> query(CARD_SELECT + "WHERE c.due <= ? ORDER BY c.due, c.id", DBConnection::mapCard, until));
    }

    // ================= поиск по названию (точное совпадение без учёта регистра)

    @Override
    public List<Card> findCardsByName(String name) {
        return tx(() -> query(CARD_SELECT + "WHERE c.name_key = ? ORDER BY c.id", DBConnection::mapCard, key(name)));
    }

    @Override
    public List<Card> findCardsByName(String name, Module module) {
        return tx(() -> query(CARD_SELECT + "WHERE c.name_key = ? AND c.module_id = ? ORDER BY c.id",
                DBConnection::mapCard, key(name), module.id()));
    }

    @Override
    public List<Module> findModulesByName(String name) {
        return tx(() -> query(MODULE_SELECT + "WHERE name_key = ? ORDER BY id", DBConnection::mapModule, key(name)));
    }

    @Override
    public List<Module> findModulesByName(String name, Folder folder) {
        return tx(() -> query(MODULE_SELECT + "WHERE name_key = ? AND folder_id = ? ORDER BY id",
                DBConnection::mapModule, key(name), folder.id()));
    }

    @Override
    public List<Folder> findFoldersByName(String name) {
        return tx(() -> query(FOLDER_SELECT + "WHERE name_key = ? ORDER BY id", DBConnection::mapFolder, key(name)));
    }

    @Override
    public List<Folder> findFoldersByName(String name, Folder parent) {
        return tx(() -> query(FOLDER_SELECT + "WHERE name_key = ? AND parent_id = ? ORDER BY id",
                DBConnection::mapFolder, key(name), parent.id()));
    }

    // ================= поиск по части названия (strpos, а не LIKE: не нужно экранировать % и _)

    @Override
    public List<Folder> searchFolders(String text) {
        return tx(() -> query(FOLDER_SELECT + "WHERE id <> " + ROOT_ID + " AND strpos(name_key, ?) > 0 ORDER BY id",
                DBConnection::mapFolder, key(text)));
    }

    @Override
    public List<Module> searchModules(String text) {
        return tx(() -> query(MODULE_SELECT + "WHERE strpos(name_key, ?) > 0 ORDER BY id",
                DBConnection::mapModule, key(text)));
    }

    @Override
    public List<Card> searchCards(String text) {
        return tx(() -> query(CARD_SELECT + "WHERE strpos(c.search_text, ?) > 0 ORDER BY c.id",
                DBConnection::mapCard, key(text)));
    }

    // ================= удаление (каскад делает сама база: ON DELETE CASCADE)

    @Override
    public void delete(Card card) {
        tx(() -> update("DELETE FROM cards WHERE id = ?", card.id()));
    }

    @Override
    public void delete(Module module) {
        tx(() -> update("DELETE FROM modules WHERE id = ?", module.id()));
    }

    @Override
    public void delete(Folder folder) {
        if (folder.id() == ROOT_ID) {
            throw new IllegalArgumentException("The root folder cannot be deleted");
        }
        tx(() -> update("DELETE FROM folders WHERE id = ?", folder.id()));
    }

    // ================= настройки и закрытие

    @Override
    public Optional<String> getSetting(String key) {
        return tx(() -> query("SELECT value FROM settings WHERE key = ?", rs -> rs.getString(1), key)
                .stream().findFirst());
    }

    @Override
    public void setSetting(String key, String value) {
        tx(() -> update("INSERT INTO settings (key, value) VALUES (?, ?)"
                + " ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value", key, value));
    }

    @Override
    public void close() {
        closeQuietly(connection);
    }
}
