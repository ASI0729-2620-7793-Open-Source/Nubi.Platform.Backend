package com.acme.nubi.platform.reporting.domain.model;

import java.util.List;
import java.util.Map;

/**
 * Datos ya agregados de un reporte de progreso.
 *
 * <p>Se construye una sola vez por generación y se consume en dos sitios: la
 * plantilla Thymeleaf (gráficos Chart.js) y la vista previa JSON. Los mapas
 * conservan el orden de inserción, porque el orden de las etiquetas también es
 * el orden en que se pintan las barras y la línea.
 */
public final class ReportData {

    private final Long profileId;
    private final String childName;
    private final int windowDays;
    private final String fromDay;
    private final String toDay;
    private final String generatedAt;

    /** Animo: CALM / RESTLESS / ALTERED / CRISIS. */
    private final Map<String, Long> emotions;
    /** Detonantes sensoriales de las sesiones SOS. */
    private final Map<String, Long> sensory;
    /** Frecuencia de uso de los pictogramas del tablero CAA. */
    private final Map<String, Long> activities;
    /** Registros por dia a lo largo de la ventana. */
    private final Map<String, Long> evolution;

    private final long moodTotal;
    private final long sosTotal;
    private final long calmTotal;
    private final long recordsTotal;

    public ReportData(Long profileId,
                      String childName,
                      int windowDays,
                      String fromDay,
                      String toDay,
                      String generatedAt,
                      Map<String, Long> emotions,
                      Map<String, Long> sensory,
                      Map<String, Long> activities,
                      Map<String, Long> evolution,
                      long moodTotal,
                      long sosTotal,
                      long calmTotal,
                      long recordsTotal) {
        this.profileId = profileId;
        this.childName = childName;
        this.windowDays = windowDays;
        this.fromDay = fromDay;
        this.toDay = toDay;
        this.generatedAt = generatedAt;
        this.emotions = emotions;
        this.sensory = sensory;
        this.activities = activities;
        this.evolution = evolution;
        this.moodTotal = moodTotal;
        this.sosTotal = sosTotal;
        this.calmTotal = calmTotal;
        this.recordsTotal = recordsTotal;
    }

    public Long getProfileId() {
        return profileId;
    }

    public String getChildName() {
        return childName;
    }

    public int getWindowDays() {
        return windowDays;
    }

    public String getFromDay() {
        return fromDay;
    }

    public String getToDay() {
        return toDay;
    }

    public String getGeneratedAt() {
        return generatedAt;
    }

    public Map<String, Long> getEmotions() {
        return emotions;
    }

    public Map<String, Long> getSensory() {
        return sensory;
    }

    public Map<String, Long> getActivities() {
        return activities;
    }

    public Map<String, Long> getEvolution() {
        return evolution;
    }

    public long getMoodTotal() {
        return moodTotal;
    }

    public long getSosTotal() {
        return sosTotal;
    }

    public long getCalmTotal() {
        return calmTotal;
    }

    public long getRecordsTotal() {
        return recordsTotal;
    }

    /** Total de puntos de las tres graficas de barras/torta. */
    public List<String> emotionKeys() {
        return List.copyOf(emotions.keySet());
    }
}
