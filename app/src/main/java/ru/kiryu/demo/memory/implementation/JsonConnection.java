package ru.kiryu.demo.memory.implementation;

import java.nio.file.Path;

/**
 * Заглушка: хранение в одном JSON-файле.
 * <p>
 * План: в конструкторе прочитать файл и передать данные через {@code restore(...)} /
 * {@code restoreSetting(...)}; переопределить {@code on...Saved} / {@code on...Deleted} /
 * {@code onSettingChanged}, чтобы перезаписывать файл (через временный файл и атомарное переименование).
 * В JSON храните тип состояния повторения рядом с данными, например {@code "type": "SM2"}.
 */
public class JsonConnection extends CachedConnection {

    public JsonConnection(Path file) {
        throw new UnsupportedOperationException("JsonConnection ещё не реализован");
    }
}
