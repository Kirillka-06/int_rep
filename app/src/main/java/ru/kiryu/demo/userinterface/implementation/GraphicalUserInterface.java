package ru.kiryu.demo.userinterface.implementation;

import ru.kiryu.demo.service.StudyService;
import ru.kiryu.demo.userinterface.UserInterface;

/**
 * Заглушка под графический интерфейс. Он должен вызывать те же методы {@link StudyService},
 * что и консольный; цикл событий (Swing/JavaFX) заменяет цикл {@code while}.
 */
public class GraphicalUserInterface implements UserInterface {

    public GraphicalUserInterface(StudyService service) {
        throw new UnsupportedOperationException("GraphicalUserInterface ещё не реализован");
    }

    @Override
    public void run() {
        throw new UnsupportedOperationException("GraphicalUserInterface ещё не реализован");
    }
}
