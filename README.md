# Интервальное повторение (demo)

Консольная программа для интервального повторения карточек. Java 17+.

## Сборка и запуск

```
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out demo.Main
```

Windows (PowerShell):

```
javac -encoding UTF-8 -d out (Get-ChildItem -Recurse src -Filter *.java).FullName
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp out demo.Main
```

## Кодировка консоли

Программа сама берёт кодировку консоли (например, Cp866 в Windows) и пишет и читает в ней. Все сообщения
используют только ASCII и кириллицу, поэтому они отображаются в любой кодовой странице.

Если вместо кириллицы всё равно «?» или программа пишет, что не удалось распознать символы, задайте кодировку явно:

```
java -Dapp.encoding=Cp866 -cp out demo.Main      # или Cp1251, UTF-8
```

То же можно сделать переменной окружения `APP_ENCODING`. Если запускаете через Gradle (`gradlew run`), добавьте
в `app/build.gradle.kts`:

```kotlin
tasks.named<JavaExec>("run") {
    standardInput = System.in
    systemProperty("app.encoding", "UTF-8")   // подберите значение под вашу консоль или IDE
}
```

Параметры запуска (необязательные): `--storage memory|json|file|db`, `--path <путь>`, `--ui cli|gui`.
Пока реализованы только `memory` и `cli`, остальные варианты это заглушки.

## Самопроверка

```
javac -encoding UTF-8 -cp out -d testout test/demo/SelfCheck.java
java -cp out:testout demo.SelfCheck
```

(в Windows разделитель пути в `-cp` это `;`)

## Структура

- `entity` — данные: `Entity` (общий тип), `Card`, `Module`, `Folder`, состояния повторения (`state`)
- `time` — управляемые часы `TimeProvider`
- `repetitionmodel` — алгоритмы (`SM2`, заглушка `FSRS`)
- `memory` — интерфейс хранилища и реализации (`InMemoryConnection`, заглушки `JsonConnection`, `FileStructureConnection`, `DBConnection`)
- `service` — `StudyService`, вся логика (включая поиск, изменение, перемещение и удаление папок, модулей и карт)
- `userinterface` — `CommandLineInterface`, заглушка `GraphicalUserInterface`
- `App` собирает всё и запускает интерфейс, `Main` точка входа
