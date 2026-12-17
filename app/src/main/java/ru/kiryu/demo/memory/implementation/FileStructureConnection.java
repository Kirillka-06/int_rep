package ru.kiryu.demo.memory.implementation;

import java.nio.file.Path;

/**
 * Заглушка: хранение в виде дерева папок и файлов (папка = каталог, модуль = каталог с картами,
 * карта = файл).
 * <p>
 * План:
 * <ul>
 *   <li>в каждом каталоге служебный файл {@code .meta} с типом (folder/module) и id;</li>
 *   <li>карта лежит в файле с именем, полученным из названия (недопустимые символы кодировать),
 *       внутри id, название, содержимое и состояние повторения;</li>
 *   <li>при старте обойти дерево, передать объекты через {@code restore(...)}, id хранить внутри файлов;</li>
 *   <li>переименование и перенос это {@code Files.move}, запись файла через временный файл
 *       и атомарное переименование;</li>
 *   <li>настройки в файле {@code .settings} в корне.</li>
 * </ul>
 */
public class FileStructureConnection extends CachedConnection {

    public FileStructureConnection(Path root) {
        throw new UnsupportedOperationException("FileStructureConnection ещё не реализован");
    }
}
