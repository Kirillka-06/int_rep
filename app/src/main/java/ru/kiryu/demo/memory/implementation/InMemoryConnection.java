package ru.kiryu.demo.memory.implementation;

/**
 * Хранилище только в оперативной памяти: данные живут, пока работает программа.
 * Вся логика находится в {@link CachedConnection}, хуки записи здесь не переопределяются.
 */
public class InMemoryConnection extends CachedConnection {
}
