package ru.emotioncontrol.core.time

import java.time.ZonedDateTime

/** Текущее время в текущем часовом поясе. Пояс читается при каждом вызове: он может смениться, пока приложение запущено. */
fun interface AppClock {
    fun now(): ZonedDateTime
}
