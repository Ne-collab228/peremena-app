package com.schedulewidget;

/** Вариант сборки. В обычном приложении TEST=false; тестовая сборка (build-test.sh) подменяет на true: отдельный пакет, демо-данные и экран «Перемена ТЕСТ». */
final class Flavor {
    static final boolean TEST = false;
    private Flavor() { }
}
