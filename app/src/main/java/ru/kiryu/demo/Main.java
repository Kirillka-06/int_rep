package ru.kiryu.demo;

import ru.kiryu.demo.userinterface.implementation.ConsoleEncoding;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;

public class Main {

    public static void main(String[] args) {
        try (App app = new App(args)) {
            app.run();
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException e) {
            // сообщения по-русски: пишем в кодировке консоли, а не в кодировке по умолчанию
            PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, ConsoleEncoding.output());
            err.println("Не удалось запустить: " + e.getMessage());
            System.exit(2);
        }
    }
}
