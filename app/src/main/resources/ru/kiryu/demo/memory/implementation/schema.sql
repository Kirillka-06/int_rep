-- Структура базы данных PostgreSQL (версия 1).
-- Выполняется целиком в одной транзакции, когда в базе нет ни одной таблицы программы.

CREATE TABLE schema_info (
    version INTEGER NOT NULL
);
INSERT INTO schema_info (version) VALUES (1);

-- Настройки программы: активная модель повторения, сдвиг времени и т.п.
CREATE TABLE settings (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

-- name_key: название в нижнем регистре, его считает программа (а не БД), поэтому
-- сравнение без учёта регистра не зависит от локали PostgreSQL и работает для кириллицы.

CREATE TABLE folders (
    id        BIGSERIAL PRIMARY KEY,
    parent_id BIGINT REFERENCES folders (id) ON DELETE CASCADE,
    name      TEXT NOT NULL,
    name_key  TEXT NOT NULL,
    -- родителя нет только у корня (id = 1)
    CONSTRAINT folders_only_root_has_no_parent CHECK ((id = 1) = (parent_id IS NULL))
);
CREATE UNIQUE INDEX folders_unique_name ON folders (parent_id, name_key);

INSERT INTO folders (id, parent_id, name, name_key) VALUES (1, NULL, 'Корень', 'корень');
ALTER SEQUENCE folders_id_seq RESTART WITH 2;

CREATE TABLE modules (
    id        BIGSERIAL PRIMARY KEY,
    folder_id BIGINT NOT NULL REFERENCES folders (id) ON DELETE CASCADE,
    name      TEXT NOT NULL,
    name_key  TEXT NOT NULL
);
CREATE UNIQUE INDEX modules_unique_name ON modules (folder_id, name_key);

-- Общие для всех алгоритмов поля (due, last_review) лежат в cards: по due строится индекс
-- для выборки карт, которым пора повторяться. Поля конкретного алгоритма лежат в своей таблице.
-- search_text: название, тема и содержание в нижнем регистре через перевод строки (для поиска).
CREATE TABLE cards (
    id          BIGSERIAL PRIMARY KEY,
    module_id   BIGINT NOT NULL REFERENCES modules (id) ON DELETE CASCADE,
    name        TEXT NOT NULL,
    name_key    TEXT NOT NULL,
    topic       TEXT NOT NULL,
    body        TEXT NOT NULL,
    search_text TEXT NOT NULL,
    due         TIMESTAMP NOT NULL,
    last_review TIMESTAMP
);
CREATE UNIQUE INDEX cards_unique_name ON cards (module_id, name_key);
CREATE INDEX cards_due ON cards (due);

CREATE TABLE sm2_state (
    card_id       BIGINT PRIMARY KEY REFERENCES cards (id) ON DELETE CASCADE,
    ease_factor   DOUBLE PRECISION NOT NULL,
    interval_days INTEGER NOT NULL,
    repetitions   INTEGER NOT NULL
);

CREATE TABLE fsrs_state (
    card_id    BIGINT PRIMARY KEY REFERENCES cards (id) ON DELETE CASCADE,
    stability  DOUBLE PRECISION NOT NULL,
    difficulty DOUBLE PRECISION NOT NULL,
    lapses     INTEGER NOT NULL
);
