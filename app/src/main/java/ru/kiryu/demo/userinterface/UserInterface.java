package ru.kiryu.demo.userinterface;

/** Интерфейс пользователя (консоль, окно...). Работает только через StudyService. */
public interface UserInterface {

    /** Запускает цикл взаимодействия и возвращается, когда пользователь вышел из программы. */
    void run();
}
