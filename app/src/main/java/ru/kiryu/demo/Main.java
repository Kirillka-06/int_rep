package ru.kiryu.demo;

public class Main {

    public static void main(String[] args) {
        try (App app = new App(args)) {
            app.run();
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            System.err.println("Не удалось запустить: " + e.getMessage());
            System.exit(2);
        }
    }
}
