package org.fossify.calendar.captura

/**
 * Un evento leido de una captura de pantalla, tal cual lo devuelve el servidor.
 * Las fechas y horas vienen como texto ("2026-12-19", "15:30") para no depender de la zona
 * horaria del servidor: el telefono las convierte a su hora local.
 */
data class EventoCaptura(
    val titulo: String,
    val fecha: String,
    val horaInicio: String,
    val horaFin: String,
    val lugar: String,
    val todoElDia: Boolean
)
